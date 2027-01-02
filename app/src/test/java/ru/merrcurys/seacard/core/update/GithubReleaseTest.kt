package ru.merrcurys.seacard.core.update
import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class GithubReleaseTest {
 val manifest="""{"packageName":"ru.ivansmirnov.karman","versionCode":56,"versionName":"4.0.1","tag":"v4.0.1","assets":{"Karman-arm64.apk":{"sha256":"${"a".repeat(64)}","bytes":100},"Karman-universal.apk":{"sha256":"${"b".repeat(64)}","bytes":200}}}"""
 @Test fun onlyNewVersionAndCorrectAbi(){
  val arm=GithubRelease.read(manifest,55,"arm64-v8a")!!
  assertEquals("https://github.com/ivan-s-2001/SeaCard/releases/download/v4.0.1/Karman-arm64.apk",arm.url)
  assertEquals(200L,GithubRelease.read(manifest,55,"x86_64")!!.bytes)
  assertNull(GithubRelease.read(manifest,56,"arm64-v8a"));assertNull(GithubRelease.read(manifest,57,"arm64-v8a"))
 }
 @Test fun rejectUntrustedMetadataAndRedirects(){
  for(bad in listOf(manifest.replace("ru.ivansmirnov.karman","other.app"),manifest.replace("v4.0.1","../x"),manifest.replace("100}","100000001}")))assertTrue(runCatching{GithubRelease.read(bad,55,"arm64-v8a")}.isFailure)
  assertTrue(GithubRelease.allows(URI("https://release-assets.githubusercontent.com/asset")))
  assertFalse(GithubRelease.allows(URI("https://github.com.evil.example/a")))
  assertFalse(GithubRelease.allows(URI("http://github.com/a")))
  assertFalse(GithubRelease.allows(URI("https://github.com@evil.example/a")))
 }
}
