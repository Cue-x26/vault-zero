package com.flame26.vaultzero.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.SystemNativeLibraryLoader
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.domain.service.ImportService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class ImportExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var rustEngine: DefaultRustEngine
    private lateinit var schemaRepo: RustSchemaRepository
    private lateinit var recordRepo: RustRecordRepository
    private lateinit var tempStorageService: TempStorageService
    private lateinit var importService: ImportService
    private lateinit var exportService: ExportService

    @Before
    fun setUp() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            dbFile = tempFolder.newFile("import_export_test.db")
            rustEngine = DefaultRustEngine(loader = SystemNativeLibraryLoader())
            assertTrue("Native vault_core must be loaded for JVM FFI tests", rustEngine.isLoaded)
            rustEngine.dbInit(dbFile.absolutePath).getOrThrow()

            val dbPathProvider = { dbFile.absolutePath }
            schemaRepo = RustSchemaRepository(rustEngine, dbPathProvider)
            recordRepo = RustRecordRepository(rustEngine, dbPathProvider)
            tempStorageService = TempStorageService(context)
            importService = ImportService(schemaRepo, recordRepo, rustEngine, dbPathProvider)
            exportService = ExportService(recordRepo, tempStorageService, rustEngine, dbPathProvider)
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            rustEngine.dbClose(dbFile.absolutePath)
        }
    }

    @Test
    fun testHeaderNormalizationViaRustFfi() {
        val raw = listOf("  Name  ", "", "Name", "\uFEFFPrice", "", "A".repeat(80), "Café 😊")
        val normalized = rustEngine.normalizeHeaders(raw)

        assertEquals("Name", normalized[0])
        assertEquals("Column A", normalized[1])
        assertEquals("Name (1)", normalized[2])
        assertEquals("Price", normalized[3])
        assertEquals("Column B", normalized[4])
        assertEquals(60, normalized[5].length)
        assertEquals("Café 😊", normalized[6])
    }

    @Test
    fun testSanitizeFileNameAndSheetNameViaRustFfi() {
        assertEquals("My_Database", rustEngine.sanitizeFileName("My / Database *"))
        assertEquals("database", rustEngine.sanitizeFileName("   "))
        assertEquals("test___db", rustEngine.sanitizeFileName("___test___db___"))
        assertEquals("Vault_Donn_es", rustEngine.sanitizeFileName("Vault Données"))
        assertEquals("database", rustEngine.sanitizeFileName("🔥🔥🔥"))

        assertEquals("My _ Sheet _1_", rustEngine.sanitizeSheetName("My / Sheet [1]"))
        assertEquals("Database", rustEngine.sanitizeSheetName(""))
        assertEquals(31, rustEngine.sanitizeSheetName("Données_" + "x".repeat(40)).count())
    }

    @Test
    fun testCsvFormulaInjectionNeutralizationViaRustFfi() {
        assertEquals("'=1+1", rustEngine.sanitizeCsvCell("=1+1"))
        assertEquals("'@SUM(A1:B2)", rustEngine.sanitizeCsvCell("@SUM(A1:B2)"))
        assertEquals("'\tcmd", rustEngine.sanitizeCsvCell("\tcmd"))
        assertEquals("'|calc", rustEngine.sanitizeCsvCell("|calc"))
        assertEquals("'\rtest", rustEngine.sanitizeCsvCell("\rtest"))
        assertEquals("'   =2+2", rustEngine.sanitizeCsvCell("   =2+2"))
        assertEquals("'   @alert()", rustEngine.sanitizeCsvCell("   @alert()"))

        // Valid numbers must NOT be prefixed
        assertEquals("-42", rustEngine.sanitizeCsvCell("-42"))
        assertEquals("+123", rustEngine.sanitizeCsvCell("+123"))
        assertEquals("-3.14159", rustEngine.sanitizeCsvCell("-3.14159"))
        assertEquals("-1.5e-3", rustEngine.sanitizeCsvCell("-1.5e-3"))

        // Non-numeric leading sign strings must be neutralized
        assertEquals("'+1-555-0100", rustEngine.sanitizeCsvCell("+1-555-0100"))
        assertEquals("'-cmd", rustEngine.sanitizeCsvCell("-cmd"))
        assertEquals("'+", rustEngine.sanitizeCsvCell("+"))
        assertEquals("'-", rustEngine.sanitizeCsvCell("-"))
        assertEquals("Normal Text", rustEngine.sanitizeCsvCell("Normal Text"))
    }

    @Test
    fun testErrorSanitizerRedactsPathsAndCodes() {
        val err = "Exception: Failed to open /data/user/0/com.flame26.vaultzero/databases/characters.db (code 19 SQLITE_CONSTRAINT_UNIQUE)"
        val sanitized = ErrorSanitizer.sanitize(err)

        assertFalse(sanitized.contains("Exception:"))
        assertFalse(sanitized.contains("/data/user/0"))
        assertFalse(sanitized.contains("(code 19"))
        assertTrue(sanitized.contains("[path]"))
    }

    @Test
    fun testCsvImportPreviewAndExportRoundTripViaRust() = runBlocking {
        val csvFile = tempFolder.newFile("sample.csv").apply {
            writeText(
                "\uFEFFName,Description,\"Price, USD\",FormulaCheck\n" +
                    "Widget A,\"A great, durable widget\",-19.99,=SUM(A1:B1)\n" +
                    "\"Widget \"\"B\"\"\",Unicode Café ☕,29.50,\n"
            )
        }

        val headers = importService.parseHeaders(csvFile, isExcel = false)
        assertEquals(listOf("Name", "Description", "Price, USD", "FormulaCheck"), headers)

        val preview = importService.parsePreviewRows(csvFile, isExcel = false, limit = 5)
        assertEquals(2, preview.size)
        assertEquals("Widget A", preview[0][0])
        assertEquals("=SUM(A1:B1)", preview[0][3])

        val db = importService.importDatabase("CSV Widgets", csvFile, isExcel = false)
        val records = recordRepo.getRecordsForDatabase(db.id)
        assertEquals(2, records.size)

        val exportDir = tempFolder.newFolder("csv_out")
        val exported = exportService.exportToCsv(db, db.fields, outputDirectory = exportDir)
        assertTrue(exported.exists())
        val csvText = exported.readText()
        assertTrue(csvText.contains("'=SUM(A1:B1)"))
        assertTrue(csvText.contains("-19.99"))
        assertTrue(csvText.contains("Unicode Café ☕"))
    }

    @Test
    fun testSparseExcelWithRichSharedStringsBooleansPreviewAndRoundTripViaRust() = runBlocking {
        val xlsxFile = tempFolder.newFile("sparse_rich.xlsx")
        ZipOutputStream(FileOutputStream(xlsxFile)).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    <Default Extension="xml" ContentType="application/xml"/>
                    <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                    <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
                    <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                </Types>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                </Relationships>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/workbook.xml"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                    <sheets>
                        <sheet name="Data &amp; Stuff" sheetId="1" r:id="rId1"/>
                    </sheets>
                </workbook>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="2" uniqueCount="2">
                    <si><r><t>Hero </t></r><r><t>Name</t></r><rPh sb="0" eb="1"><t>Ignored</t></rPh></si>
                    <si><t>Alice</t></si>
                </sst>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                    <sheetData>
                        <row r="1">
                            <c r="A1" t="s"><v>0</v></c>
                            <c r="C1" t="inlineStr"><is><t>Active</t></is></c>
                            <c r="D1" t="inlineStr"><is><t>Count</t></is></c>
                        </row>
                        <row r="2">
                            <c r="A2" t="s"><v>1</v></c>
                            <c r="C2" t="b"><v>1</v></c>
                            <c r="D2" t="n"><v>42</v></c>
                        </row>
                    </sheetData>
                </worksheet>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        val sheets = importService.getExcelSheets(xlsxFile)
        assertEquals(listOf("Data & Stuff"), sheets)

        val headers = importService.parseHeaders(xlsxFile, isExcel = true, sheetName = "Data & Stuff")
        assertEquals(listOf("Hero Name", "Column A", "Active", "Count"), headers)

        val preview = importService.parsePreviewRows(xlsxFile, isExcel = true, sheetName = "Data & Stuff", limit = 5)
        assertEquals(1, preview.size)
        assertEquals(listOf("Alice", "", "true", "42"), preview[0])

        val imported = importService.importDatabase("Imported Sheet", xlsxFile, isExcel = true, sheetName = "Data & Stuff")
        assertEquals(4, imported.fields.size)
        val records = recordRepo.getRecordsForDatabase(imported.id)
        assertEquals(1, records.size)
        val fieldByName = imported.fields.associateBy { it.name }
        assertEquals("Alice", (records[0].values[fieldByName["Hero Name"]!!.id] as FieldValue.Text).textValue)
        assertEquals("true", (records[0].values[fieldByName["Active"]!!.id] as FieldValue.Text).textValue)

        // Export to XLSX and re-read via Rust Excel reader
        val outDir = tempFolder.newFolder("xlsx_out")
        val exported = exportService.exportToExcel(imported, imported.fields, outputDirectory = outDir)
        assertTrue(exported.exists())
        val reimportedHeaders = importService.parseHeaders(exported, isExcel = true)
        assertEquals(4, reimportedHeaders.size)
        val reimportedPreview = importService.parsePreviewRows(exported, isExcel = true, limit = 5)
        assertEquals(listOf("Alice", "", "true", "42"), reimportedPreview[0])
    }
}
