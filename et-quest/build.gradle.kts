plugins {
    id("net.neoforged.moddev")
}

val modId = "et_quest"
val modName = "ET Quest"
val modDescription = "Vanilla-styled quest mod for Minecraft 26.1.2 NeoForge with native JIV integration and external editor support."

val minecraftVersion = property("minecraft_version").toString()
val minecraftVersionRange = property("minecraft_version_range").toString()
val neoVersion = property("neo_version").toString()
val neoVersionRange = property("neo_version_range").toString()
val loaderVersionRange = property("loader_version_range").toString()
val modLicense = property("mod_license").toString()
val modAuthors = property("mod_authors").toString()
val etlibVersion = property("etlib_version").toString()
val jivVersion = property("jiv_version").toString()
val junitVersion = property("junit_version").toString()

base {
    archivesName.set("et-quest-$minecraftVersion-neoforge")
}

neoForge {
    version = neoVersion
    addModdingDependenciesTo(sourceSets.test.get())

    runs {
        create("client") {
            client()
            gameDirectory = rootProject.file("run/client")
        }
        create("server") {
            server()
            gameDirectory = rootProject.file("run/server")
            programArguments.add("--nogui")
        }
    }

    mods {
        create(modId) {
            sourceSet(sourceSets.main.get())
        }
    }
}

dependencies {
    implementation("org.jetbrains:annotations:26.0.2")
    implementation("io.github.eakerzt:etlib-26.1.2-neoforge:$etlibVersion")
    implementation("io.github.eakerzt:jiv-26.1.2-neoforge:$jivVersion")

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
