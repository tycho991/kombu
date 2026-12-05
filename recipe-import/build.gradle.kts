plugins { id("kombu.jvm.library") }

dependencies {
    // An import yields RecipeValues, the editor's typed recipe fields.
    api(project(":cookbook-client"))
    // Times of the metadata line, such as `1h, 30 Min.`.
    implementation(project(":duration-parser"))
    // The fallback recognises ingredient lines by their quantity.
    implementation(project(":ingredient-parser"))
    // Recipe pages describe their recipe in JSON-LD blocks.
    implementation(libs.kotlinx.serialization.json)
}
