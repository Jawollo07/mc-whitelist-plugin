plugins {
  java
}

dependencies {
  implementation(project(":common"))
  compileOnly("io.papermc.paper:paper-api:26.3.build.+")
  compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
}

tasks.jar {
  archiveClassifier.set("module")
}
