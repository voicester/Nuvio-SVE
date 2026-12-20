package com.nuvio.tv.livetv.source

import com.nuvio.tv.livetv.data.ChannelRepository
import com.nuvio.tv.livetv.data.GuideRepository
import com.nuvio.tv.livetv.parse.XmltvNowNextParser
import com.nuvio.tv.livetv.ui.LiveTvModel
import com.nuvio.tv.livetv.ui.SveLiveTvViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.kxml2.io.KXmlParser
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * SVE: signs in to a real Xtream server with the app's own Live TV code (the same LiveSourceManager,
 * XtreamAdapter and XMLTV parser the TV runs) and reports what Live TV would show. Runs only when
 * SVE_XTREAM_TEST is set ("user|password|server1,server2,..."); CI writes the report as notices.
 * Never prints the login.
 */
class XtreamLiveSmokeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun liveXtreamServer() {
        val spec = System.getenv("SVE_XTREAM_TEST").orEmpty().trim()
        assumeTrue("SVE_XTREAM_TEST not set", spec.isNotEmpty())
        val (user, pass, serverList) = spec.split("|").let { Triple(it[0].trim(), it[1].trim(), it[2]) }
        val servers = serverList.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val report = StringBuilder()
        var anyWorked = false
        for ((i, server) in servers.withIndex()) {
            val label = "server ${i + 1} (${server.substringAfter("://").substringBefore("/").substringBefore(":")})"
            val result = runCatching { runBlocking { probe(server, user, pass, File(tmp.root, "s$i")) } }
            val line = result.getOrElse { "$label: FAILED ${it.javaClass.simpleName}: ${it.message}" }
            if (result.isSuccess && line.contains("OK")) anyWorked = true
            report.appendLine(if (result.isSuccess) "$label: $line" else line)
        }
        val out = File(System.getProperty("user.dir"), "build/sve-xtream-smoke.txt")
        out.parentFile.mkdirs()
        out.writeText(report.toString())
        println(report)
        check(anyWorked) { "No Xtream server worked:\n$report" }
    }

    private suspend fun probe(server: String, user: String, pass: String, dir: File): String {
        dir.mkdirs()
        val io = Dispatchers.IO
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
        val fetcher = SourceFetcher(client, io)
        val store = SourceStore(dir, io)
        val channels = ChannelRepository(dir, System::currentTimeMillis, io)
        val guides = GuideRepository(dir, io)
        var ids = 0
        val manager = LiveSourceManager(
            store,
            channels,
            guides,
            IptvMetadataRepository(dir, fetcher, System::currentTimeMillis, io, "http://127.0.0.1:1/"),
            fetcher,
            StremioTvAdapter(fetcher),
            XmltvNowNextParser({ KXmlParser() }),
            { error("no preset") },
            System::currentTimeMillis,
            { "s${++ids}" },
            io,
            pack = PackStore(dir, io),
            scans = PackScanStore(dir, io),
            accounts = XtreamAccountStore(dir, io)
        )
        val checked = when (val r = manager.checkXtream(server, user, pass)) {
            is LiveSourceManager.CheckResult.Refused -> return "REFUSED at sign-in: ${r.reason}"
            is LiveSourceManager.CheckResult.Ready -> r.checked
        }
        val added = manager.add(checked)
        if (added !is LiveSourceManager.AddResult.Added) return "REFUSED at add: $added"
        val refreshed = manager.refresh(added.source.id)
        val all = channels.latest()
        val lineup = LiveTvModel.lineup(all, listOf(added.source.id), null, emptySet())
        val groups = lineup.channels.groupBy(SveLiveTvViewModel::groupOf)
        val snapshot = guides.guides.value[added.source.id]
        val refs = LiveTvModel.guideRefs(
            lineup.channels,
            LiveTvModel.guideCountries(store.sources.value),
            guides.guides.value,
            emptyMap()
        )
        val now = System.currentTimeMillis()
        val rows = LiveTvModel.rows(lineup.channels, lineup.numbers, refs, guides.guides.value, now)
        val withNow = rows.count { it.now != null }
        val withLogo = lineup.channels.count { !it.logo.isNullOrBlank() }
        val streamKinds = all.flatMap { it.streams }.groupingBy { s ->
            s.url.substringBefore('?').substringAfterLast('.', "none").take(5)
        }.eachCount()
        val sample = rows.filter { it.now != null }.take(3).joinToString(" | ") { "${it.number} ${it.shownName}: ${it.now?.title}" }
        val expires = checked.source.account?.expiresAtMs?.let { java.time.Instant.ofEpochMilli(it).toString().take(10) }
        return buildString {
            append("OK channels=${lineup.channels.size} groups=${groups.size} logos=$withLogo ")
            append("streamTypes=$streamKinds expires=$expires maxConn=${checked.source.account?.maxConnections} ")
            append("guideChannels=${snapshot?.channels?.size ?: 0} matched=${refs.size} nowPlaying=$withNow ")
            append("refreshError=${refreshed?.lastError} topGroups=${groups.entries.sortedByDescending { it.value.size }.take(5).joinToString { "${it.key}(${it.value.size})" }} ")
            append("sample=[$sample]")
        }
    }
}
