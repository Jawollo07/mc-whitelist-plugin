plugins {
  `java-library`
}

dependencies {
  implementation("org.mariadb.jdbc:mariadb-java-client:3.5.3")
  implementation("org.snakeyaml:snakeyaml-engine:2.9")
  compileOnly("com.google.code.gson:gson:2.15.0")
  compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
}
