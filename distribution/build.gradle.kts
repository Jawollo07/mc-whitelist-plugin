plugins {
  java
  id("com.gradleup.shadow")
}

dependencies {
  implementation(project(":velocity"))
  implementation(project(":paper"))
}

tasks.shadowJar {
  archiveFileName.set("mc-whitelist-plugin.jar")
  archiveClassifier.set("")
  destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
  mergeServiceFiles()
}

tasks.jar {
  enabled = false
}

tasks.build {
  dependsOn(tasks.shadowJar)
}
