import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import groovy.json.JsonSlurper
import groovy.json.JsonOutput

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.detekt)
}

detekt {
    source.setFrom(files("src"))
    baseline = rootProject.file("config/detekt/baseline-shared.xml")
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    jvmTarget = "11"
}

room {
    schemaDirectory("$projectDir/schemas")
}

// Native tests cannot use Android assets. Generate test-only constants from the exact Room exports.
val migrationFixtureDirectory = layout.buildDirectory.dir("generated/iosMigrationFixture")
val generateIosMigrationFixture by tasks.registering {
    val schemaDirectory = layout.projectDirectory.dir("schemas/app.kinetic.workout.data.local.database.KineticDatabase")
    val fixtureOutput = migrationFixtureDirectory.get().file("app/kinetic/workout/data/local/database/ExportedMigrationFixture.kt").asFile
    inputs.files((11..15).map { schemaDirectory.file("$it.json") })
    outputs.dir(migrationFixtureDirectory)
    mustRunAfter(tasks.matching { it.name.startsWith("ksp") })
    doLast {
        fun quoted(value: String) = JsonOutput.toJson(value).replace("$", "\\$")
        fun schema(version: Int) = (JsonSlurper().parse(schemaDirectory.file("$version.json").asFile) as Map<*, *>)["database"] as Map<*, *>
        val baseline = schema(11)
        val current = schema(15)
        fun statementsFor(version: Int) = buildList {
            val definition = schema(version)
            for (entity in definition["entities"] as List<*>) {
                val table = entity as Map<*, *>
                fun sql(value: Any?) = value.toString().replace("\${TABLE_NAME}", table["tableName"].toString())
                add(sql(table["createSql"]))
                for (index in (table["indices"] as? List<*>).orEmpty()) add(sql((index as Map<*, *>)["createSql"]))
            }
            for (view in (definition["views"] as? List<*>).orEmpty()) {
                val definition = view as Map<*, *>
                add(definition["createSql"].toString().replace("\${VIEW_NAME}", definition["viewName"].toString()))
            }
            addAll((definition["setupQueries"] as List<*>).map { it.toString() })
            add("PRAGMA user_version = $version")
        }
        val statements = statementsFor(11)
        val previousStatements = statementsFor(12)
        val version13Statements = statementsFor(13)
        val version14Statements = statementsFor(14)
        val snapshots = (baseline["entities"] as List<*>).map { entity ->
            val table = entity as Map<*, *>
            val columns = (table["fields"] as List<*>).map { "`${(it as Map<*, *>)["columnName"]}`" }
            "SELECT ${columns.joinToString(" || '|' || ") { "quote($it)" }} FROM `${table["tableName"]}` ORDER BY ${columns.joinToString()}"
        }
        val output = fixtureOutput
        output.parentFile.mkdirs()
        output.writeText("""
            package app.kinetic.workout.data.local.database

            internal object ExportedMigrationFixture {
                const val baselineIdentity = ${quoted(baseline["identityHash"].toString())}
                const val previousIdentity = ${quoted(schema(12)["identityHash"].toString())}
                const val version13Identity = ${quoted(schema(13)["identityHash"].toString())}
                const val version14Identity = ${quoted(schema(14)["identityHash"].toString())}
                const val currentIdentity = ${quoted(current["identityHash"].toString())}
                val createBaseline = listOf(
                    ${statements.joinToString(",\n                    ") { quoted(it) }}
                )
                val createVersion12 = listOf(
                    ${previousStatements.joinToString(",\n                    ") { quoted(it) }}
                )
                val createVersion13 = listOf(
                    ${version13Statements.joinToString(",\n                    ") { quoted(it) }}
                )
                val createVersion14 = listOf(
                    ${version14Statements.joinToString(",\n                    ") { quoted(it) }}
                )
                val snapshotQueries = listOf(
                    ${snapshots.joinToString(",\n                    ") { quoted(it) }}
                )
            }
        """.trimIndent())
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-opt-in=kotlin.uuid.ExperimentalUuidApi")
    }

    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        iosTest {
            kotlin.srcDir(migrationFixtureDirectory)
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.room.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.koin.core)
            implementation(libs.ktor.client.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.koin.android)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidInstrumentedTest.dependencies {
            implementation(libs.androidx.junit)
            implementation(libs.androidx.test.runner)
        }
    }
}

tasks.matching { it.name == "compileTestKotlinIosArm64" || it.name == "compileTestKotlinIosSimulatorArm64" }
    .configureEach { dependsOn(generateIosMigrationFixture) }

dependencies {
    add("kspAndroid", libs.room.compiler)
    add("kspIosArm64", libs.room.compiler)
    add("kspIosSimulatorArm64", libs.room.compiler)
}


android {
    namespace = "app.kinetic.workout.shared"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions {
        targetSdk = libs.versions.android.targetSdk.get().toInt()
    }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
