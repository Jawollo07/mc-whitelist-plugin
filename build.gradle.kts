plugins {
  base
  id("xyz.jpenilla.run-velocity") version "3.1.0" apply false
  id("com.gradleup.shadow") version "8.3.0" apply false
}

allprojects {
  group = "de.jawollo07"
  version = "1.0.0-SNAPSHOT"

  repositories {
    maven(url = "https://repo.papermc.io/repository/maven-public/")
    maven(url = "https://repo.opencollab.dev/main/")
    mavenCentral()
  }
}

tasks.named("build") {
  dependsOn(subprojects.map { "${it.path}:build" })
  dependsOn(":distribution:shadowJar")
}

tasks.register("runVelocity") {
  group = "run"
  description = "Runs the Velocity development server with the Velocity module."
  dependsOn(":velocity:runVelocity")
}
