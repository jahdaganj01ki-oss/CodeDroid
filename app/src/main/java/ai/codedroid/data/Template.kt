package ai.codedroid.data

/** Minimal Kotlin + Jetpack Compose Android template with a GitHub Actions build. */
object Template {

    fun files(appName: String, packageName: String): Map<String, String> {
        val packagePath = packageName.replace('.', '/')
        return linkedMapOf(
            "README.md" to "# $appName\n\nErstellt mit CodeDroid. Builds laufen via GitHub Actions.\n",
            ".gitignore" to ".gradle/\nbuild/\napp/build/\nlocal.properties\n",
            "settings.gradle.kts" to """
                pluginManagement {
                    repositories {
                        google()
                        mavenCentral()
                        gradlePluginPortal()
                    }
                }
                dependencyResolutionManagement {
                    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                    repositories {
                        google()
                        mavenCentral()
                    }
                }
                rootProject.name = "$appName"
                include(":app")
            """.trimIndent() + "\n",
            "build.gradle.kts" to """
                plugins {
                    alias(libs.plugins.android.application) apply false
                    alias(libs.plugins.kotlin.android) apply false
                    alias(libs.plugins.kotlin.compose) apply false
                }
            """.trimIndent() + "\n",
            "gradle.properties" to "org.gradle.jvmargs=-Xmx2g\nandroid.useAndroidX=true\nkotlin.code.style=official\n",
            "gradle/libs.versions.toml" to """
                [versions]
                agp = "8.7.3"
                kotlin = "2.0.21"
                composeBom = "2024.12.01"
                activityCompose = "1.9.3"
                coreKtx = "1.15.0"
                junit = "4.13.2"

                [libraries]
                androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
                androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
                androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
                androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
                androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
                junit = { group = "junit", name = "junit", version.ref = "junit" }

                [plugins]
                android-application = { id = "com.android.application", version.ref = "agp" }
                kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
                kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
            """.trimIndent() + "\n",
            "gradle/wrapper/gradle-wrapper.properties" to
                "distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\n" +
                "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.9-bin.zip\n" +
                "zipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n",
            "app/build.gradle.kts" to """
                plugins {
                    alias(libs.plugins.android.application)
                    alias(libs.plugins.kotlin.android)
                    alias(libs.plugins.kotlin.compose)
                }

                android {
                    namespace = "$packageName"
                    compileSdk = 35

                    defaultConfig {
                        applicationId = "$packageName"
                        minSdk = 26
                        targetSdk = 35
                        versionCode = 1
                        versionName = "0.1.0"
                    }

                    buildTypes {
                        release {
                            isMinifyEnabled = false
                        }
                    }
                    buildFeatures { compose = true }
                    compileOptions {
                        sourceCompatibility = JavaVersion.VERSION_17
                        targetCompatibility = JavaVersion.VERSION_17
                    }
                    kotlinOptions { jvmTarget = "17" }
                }

                dependencies {
                    implementation(libs.androidx.core.ktx)
                    implementation(libs.androidx.activity.compose)
                    implementation(platform(libs.androidx.compose.bom))
                    implementation(libs.androidx.compose.ui)
                    implementation(libs.androidx.compose.material3)
                    testImplementation(libs.junit)
                }
            """.trimIndent() + "\n",
            "app/src/main/AndroidManifest.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                    <application
                        android:allowBackup="true"
                        android:label="$appName"
                        android:supportsRtl="true"
                        android:theme="@style/Theme.App">
                        <activity
                            android:name=".MainActivity"
                            android:exported="true">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
            """.trimIndent() + "\n",
            "app/src/main/res/values/themes.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <style name="Theme.App" parent="android:Theme.Material.NoActionBar" />
                </resources>
            """.trimIndent() + "\n",
            "app/src/main/java/$packagePath/MainActivity.kt" to """
                package $packageName

                import android.os.Bundle
                import androidx.activity.ComponentActivity
                import androidx.activity.compose.setContent
                import androidx.compose.foundation.layout.Arrangement
                import androidx.compose.foundation.layout.Column
                import androidx.compose.foundation.layout.fillMaxSize
                import androidx.compose.foundation.layout.padding
                import androidx.compose.material3.MaterialTheme
                import androidx.compose.material3.Surface
                import androidx.compose.material3.Text
                import androidx.compose.ui.Alignment
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.unit.dp

                class MainActivity : ComponentActivity() {
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        setContent {
                            MaterialTheme {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(24.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("$appName", style = MaterialTheme.typography.headlineLarge)
                                        Text("Erstellt mit CodeDroid")
                                    }
                                }
                            }
                        }
                    }
                }
            """.trimIndent() + "\n",
            "app/src/test/java/$packagePath/ExampleUnitTest.kt" to """
                package $packageName

                import org.junit.Assert.assertEquals
                import org.junit.Test

                class ExampleUnitTest {
                    @Test
                    fun addition_isCorrect() {
                        assertEquals(4, 2 + 2)
                    }
                }
            """.trimIndent() + "\n",
            ".github/workflows/android-ci.yml" to """
                name: Android CI

                on:
                  push:
                    branches: [main]
                  pull_request:
                  workflow_dispatch:

                jobs:
                  build:
                    runs-on: ubuntu-latest
                    steps:
                      - uses: actions/checkout@v4
                      - name: Set up JDK 17
                        uses: actions/setup-java@v4
                        with:
                          distribution: temurin
                          java-version: "17"
                      - name: Set up Gradle
                        uses: gradle/actions/setup-gradle@v4
                        with:
                          gradle-version: "8.9"
                      - name: Build debug APK, run tests and lint
                        run: gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
                      - name: Upload debug APK
                        uses: actions/upload-artifact@v4
                        with:
                          name: debug-apk
                          path: app/build/outputs/apk/debug/*.apk
                          if-no-files-found: error
            """.trimIndent() + "\n"
        )
    }
}
