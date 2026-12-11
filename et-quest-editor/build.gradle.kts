plugins {
    id("net.neoforged.moddev")
}

val modId = "et_quest_editor"
val modName = "ET Quest Editor"
val modDescription = "Development-time embedded Web & AI Agent quest authoring server for ET Quest."

val minecraftVersion = property("minecraft_version").toString()
val minecraftVersionRange = property("minecraft_version_range").toString()
val neoVersion = property("neo_version").toString()
val neoVersionRange = property("neo_version_range").toString()
val loaderVersionRange = property("loader_version_range").toString()
val modLicense = property("mod_license").toString()
val modAuthors = property("mod_authors").toString()
val etlibVersion = property("etlib_version").toString()
val junitVersion = property("junit_version").toString()

base {
    archivesName.set("et-quest-editor-$minecraftVersion-neoforge")
}

neoForge {
    version = neoVersion
    addModdingDependenciesTo(sourceSets.test.get())

    runs {
        create("client") {
            client()
            gameDirectory = rootProject.file("run/editor-client")
        }
        create("server") {
            server()
            gameDirectory = rootProject.file("run/editor-server")
            programArguments.add("--nogui")
        }
    }

    mods {
        create(modId) {
            sourceSet(sourceSets.main.get())
        }
        create("et_quest") {
            sourceSet(project(":et-quest").extensions.getByType<SourceSetContainer>().getByName("main"))
        }
    }
}

dependencies {
    implementation(project(":et-quest"))
    implementation("io.github.eakerzt:etlib-26.1.2-neoforge:$etlibVersion")
    implementation("org.jetbrains:annotations:26.0.2")

    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val replaceProperties = mapOf(
    "minecraft_version" to minecraftVersion,
    "minecraft_version_range" to minecraftVersionRange,
    "neo_version" to neoVersion,
    "neo_version_range" to neoVersionRange,
    "loader_version_range" to loaderVersionRange,
    "mod_id" to modId,
    "mod_name" to modName,
    "mod_license" to modLicense,
    "mod_version" to project.version.toString(),
    "mod_authors" to modAuthors,
    "mod_description" to modDescription
)

tasks.processResources {
    inputs.properties(replaceProperties)
    filesMatching(listOf("META-INF/neoforge.mods.toml", "pack.mcmeta")) {
        expand(replaceProperties)
    }
}
