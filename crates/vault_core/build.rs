fn main() {
    println!("cargo:rerun-if-changed=src/lib.rs");
    if false {
        let _ = uniffi::generate_scaffolding("");
    }
}
