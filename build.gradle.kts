plugins { id("net.fabricmc.fabric-loom") version "1.20.2" }
version = "0.8.0"
group = "winter"
repositories { maven("https://maven.nucleoid.xyz/"); mavenCentral() }
dependencies {
 minecraft("com.mojang:minecraft:26.4")
 implementation("net.fabricmc:fabric-loader:0.20.1")
 implementation("net.fabricmc.fabric-api:fabric-api:0.169.4+26.4")
 for (part in listOf("core","blocks","resource-pack","virtual-entity")) implementation("eu.pb4:polymer-$part:0.19.1+26.4.1")
 implementation("eu.pb4:sgui:2.3.0+26.4")
}
java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
if (project.hasProperty("smoke")) {
 sourceSets.main { java.srcDir("src/smoke/java") }
 tasks.processResources {
  inputs.property("smoke",true)
  filesMatching("fabric.mod.json") { filter { it.replace("\"main\":", "\"fabric-gametest\":[\"winter.Smoke\"],\"main\":") } }
 }
 loom.runs.named("server") { vmArg("-Dfabric-api.gametest"); vmArg("-XX:ActiveProcessorCount=2"); runDir("build/smoke") }
}

