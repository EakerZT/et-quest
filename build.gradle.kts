plugins {
    id("net.neoforged.moddev") version "2.0.148" apply false
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")

    group = property("mod_group_id").toString()
    version = property("mod_version").toString()

    repositories {
        mavenLocal()
        maven {
            name = "NeoForged"
            url = uri("https://maven.neoforged.net/releases")
        }
        maven {
            name = "Eaker"
            url = uri("https://maven.eaker.xyz/releases")
            content {
                includeGroup("io.github.eakerzt")
            }
        }
        mavenCentral()
    }

    val javaVersion = property("java_version").toString().toInt()
    val minecraftVersion = property("minecraft_version").toString()
    val modGroupId = property("mod_group_id").toString()
    val modVersion = property("mod_version").toString()
    val modAuthors = property("mod_authors").toString()
    val modLicense = property("mod_license").toString()

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }
        withSourcesJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(javaVersion)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    extensions.configure<PublishingExtension> {
        publications {
            register<MavenPublication>("mavenJava") {
                from(components["java"])
                groupId = modGroupId
                artifactId = "${project.name}-$minecraftVersion-neoforge"
                version = modVersion

                pom {
                    name.set(project.name)
                    licenses {
                        license {
                            name.set(modLicense)
                            url.set("https://opensource.org/license/mit")
                        }
                    }
                    developers {
                        developer {
                            id.set("EakerZT")
                            name.set(modAuthors)
                        }
                    }
                }
            }
        }
        repositories {
            maven {
                name = "Eaker"
                val repoUrl = uri(
                    providers.gradleProperty("eakerRepositoryUrl")
                        .orElse("https://maven.eaker.xyz/releases")
                        .get()
                )
                url = repoUrl
                isAllowInsecureProtocol = repoUrl.scheme == "http" &&
                    (repoUrl.host == "127.0.0.1" || repoUrl.host == "localhost")
                credentials(PasswordCredentials::class)
            }
        }
    }

    tasks.register("publishToEaker") {
        group = "publishing"
        description = "Publishes ${project.name} to the self-hosted Eaker Maven repository."
        dependsOn("publishAllPublicationsToEakerRepository")
    }
}
