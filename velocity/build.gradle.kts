plugins {
  java
  id("xyz.jpenilla.run-velocity")
  id("com.gradleup.shadow")
}

dependencies {
  implementation(project(":common"))
  implementation("net.kyori:adventure-text-minimessage:5.2.0")
  compileOnly("com.velocitypowered:velocity-api:4.3.2-SNAPSHOT")
  compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
  annotationProcessor("com.velocitypowered:velocity-api:4.3.2-SNAPSHOT")
}

tasks {
  runVelocity {
    velocityVersion("4.3.2-SNAPSHOT")
  }

  jar {
    archiveClassifier.set("module")
  }
}
