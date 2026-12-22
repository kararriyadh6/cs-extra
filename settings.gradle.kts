rootProject.name = "CsExtraExtensions"

// Multi-plugin layout: every top-level folder containing a build.gradle.kts
// is automatically included as a plugin module. To add a new site later,
// just create a new folder (e.g. NewSite/) with its own build.gradle.kts
// and src/ — no changes needed here.
val disabled = listOf<String>()

File(rootDir, ".").eachDir { dir ->
    if (!disabled.contains(dir.name) && File(dir, "build.gradle.kts").exists()) {
        include(dir.name)
    }
}

fun File.eachDir(block: (File) -> Unit) {
    listFiles()?.filter { it.isDirectory }?.forEach { block(it) }
}
