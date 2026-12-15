package com.vybe.iptv

import android.app.Activity
import android.app.AlertDialog
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

class PlayerActivity : Activity() {
    private lateinit var view: PlayerView
    private lateinit var banner: LinearLayout
    private lateinit var logo: ImageView
    private lateinit var title: TextView
    private lateinit var program: TextView
    private lateinit var resolution: TextView
    private lateinit var buffering: TextView
    private lateinit var controls: LinearLayout
    private lateinit var favoriteButton: Button
    private lateinit var playButton: Button
    private lateinit var store: Store
    private var player: ExoPlayer? = null
    private var position = 0
    private var resumeAt = 0L
    private var retries = 0
    private var waitingNetwork = false
    private var format = 0
    private var quality = Quality.AUTO
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val hideControls = Runnable { banner.visibility = View.GONE; controls.visibility = View.GONE }
    private val reconnect = Runnable { if (player != null) play(asHls = retries % 2 == 1) }
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val networkWatcher = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // La connexion revient : on retente tout de suite plutôt que d'attendre le délai en cours.
            if (!waitingNetwork) return
            waitingNetwork = false
            handler.removeCallbacks(reconnect)
            handler.post(reconnect)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (queue.isEmpty()) { finish(); return }
        store = Store(this)
        quality = Quality.values().firstOrNull { it.name == store.get("quality") } ?: Quality.AUTO
        position = intent.getIntExtra("position", 0).coerceIn(0, queue.lastIndex)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = PlayerView(this)
        view.setShowSubtitleButton(true)
        val root = FrameLayout(this)
        root.addView(view)
        root.addView(buildBanner(), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        buffering = Ui.text(this, "Mise en mémoire…", 15f, Ui.LIME).apply { visibility = View.GONE }
        root.addView(buffering, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(buildControls(), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)
        view.useController = false
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()
        runCatching { connectivity?.registerNetworkCallback(request, networkWatcher) }
        prepareItem()
    }

    private fun buildBanner(): View {
        banner = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
        val p = Ui.dp(this, 16)
        banner.setPadding(p, p, p, p)
        banner.setBackgroundColor(Color.parseColor("#CC0B0B0B"))
        logo = ImageView(this)
        banner.addView(logo, LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 48)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.setPadding(p, 0, p, 0)
        title = Ui.text(this, "", 20f, Ui.LIME)
        program = Ui.text(this, "", 14f)
        texts.addView(title)
        texts.addView(program)
        resolution = Ui.text(this, "", 14f, Ui.GREY)
        texts.addView(resolution)
        banner.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return banner
    }

    /** Barre d'actions du bas, dans le même esprit que les lecteurs IPTV du commerce. */
    private fun buildControls(): View {
        controls = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
        val p = Ui.dp(this, 10)
        controls.setPadding(p, p, p, p)
        controls.setBackgroundColor(Color.parseColor("#CC0B0B0B"))
        fun action(label: String, click: () -> Unit) =
            Ui.button(this, label, click).also { controls.addView(it, LinearLayout.LayoutParams(0, wrap, 1f)) }
        action("Retour") { finish() }
        action("Chaînes") { chooseChannel() }
        action("Ajuster") { nextFormat() }
        favoriteButton = action("Favori") { toggleFavorite() }
        action("Audio") { chooseAudio() }
        action("Qualité") { chooseQuality() }
        playButton = action("Pause") { togglePlay() }
        return controls
    }

    /** Bandeau, historique et position de reprise de l'élément choisi. */
    private fun prepareItem() {
        val item = queue[position]
        retries = 0
        resumeAt = 0L
        if (item.kind != Kind.LIVE) {
            resumeAt = store.resumeAt(item)
            if (resumeAt > 0) toast("Reprise à ${clock(resumeAt)}")
        }
        store.addRecent(item)
        title.text = "${position + 1}  ·  ${item.name}"
        program.text = item.group
        resolution.text = ""
        Images.load(logo, item.logo)
        favoriteButton.text = if (item.key in store.favorites) "★ Favori" else "Favori"
        playButton.text = "Pause"
        showBanner()
        loadProgram(item)
    }

    private fun showBanner() {
        banner.visibility = View.VISIBLE
        controls.visibility = View.VISIBLE
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 5000)
    }

    private fun hideNow() {
        handler.removeCallbacks(hideControls)
        hideControls.run()
    }

    private fun toggleFavorite() {
        val item = queue[position]
        val added = store.toggleFavorite(item)
        favoriteButton.text = if (added) "★ Favori" else "Favori"
        toast(if (added) "Ajouté aux favoris" else "Retiré des favoris")
        showBanner()
    }

    private fun togglePlay() {
        val current = player ?: return
        current.playWhenReady = !current.playWhenReady
        playButton.text = if (current.playWhenReady) "Pause" else "Lecture"
        showBanner()
    }

    /** Changer de chaîne ou d'épisode sans repasser par la liste précédente. */
    private fun chooseChannel() {
        AlertDialog.Builder(this)
            .setTitle("Chaînes")
            .setSingleChoiceItems(queue.map { it.name }.toTypedArray(), position) { dialog, which ->
                dialog.dismiss()
                switchTo(which)
            }
            .show()
    }

    /** Pistes audio du flux en cours (langue doublée, version originale…). */
    private fun chooseAudio() {
        val current = player ?: return
        val groups = current.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (groups.sumOf { it.length } <= 1) { toast("Une seule piste audio disponible"); return }
        val labels = arrayListOf("Auto")
        val refs = arrayListOf<Pair<androidx.media3.common.TrackGroup, Int>?>(null)
        for (g in groups) for (i in 0 until g.length) {
            val lang = g.getTrackFormat(i).language
            labels.add(if (lang.isNullOrEmpty()) "Piste ${labels.size}" else lang.uppercase())
            refs.add(g.mediaTrackGroup to i)
        }
        AlertDialog.Builder(this).setTitle("Piste audio").setItems(labels.toTypedArray()) { _, which ->
            val ref = refs[which]
            current.trackSelectionParameters = current.trackSelectionParameters.buildUpon().apply {
                if (ref == null) clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                else setOverrideForType(TrackSelectionOverride(ref.first, ref.second))
            }.build()
        }.show()
    }

    private fun loadProgram(item: Item) {
        if (store.type != "xtream" || item.streamId.isEmpty()) return
        io.execute {
            val epg = runCatching {
                Xtream(store.get("server"), store.get("user"), store.get("pass")).epg(item.streamId)
            }.getOrDefault(emptyList())
            runOnUiThread {
                if (epg.isNotEmpty() && queue.getOrNull(position) == item) {
                    program.text = epg.joinToString("\n")
                    showBanner()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (queue.isEmpty()) return
        play(resumeAt)
    }

    override fun onStop() {
        handler.removeCallbacks(reconnect)
        savePosition()
        player?.release()
        player = null
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { connectivity?.unregisterNetworkCallback(networkWatcher) }
        io.shutdownNow()
        super.onDestroy()
    }

    /** Films et épisodes : on retient où on s'est arrêté, sauf au tout début ou à la fin. */
    private fun savePosition() {
        val current = player ?: return
        val item = queue.getOrNull(position) ?: return
        if (item.kind == Kind.LIVE) return
        val at = current.currentPosition
        val length = current.duration
        if (length <= 0) return
        resumeAt = if (at < 30_000 || at > length * 95 / 100) 0L else at
        store.saveResume(item, resumeAt)
    }

    /** Un lecteur neuf par chaîne : chacune peut exiger son User-Agent ou son Referer. */
    private fun play(at: Long = 0L, asHls: Boolean = false) {
        handler.removeCallbacks(reconnect)
        player?.release()
        val item = queue[position]
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(item.userAgent.ifEmpty { USER_AGENT })
            .setAllowCrossProtocolRedirects(true)
        if (item.referer.isNotEmpty()) http.setDefaultRequestProperties(mapOf("Referer" to item.referer))
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))

        var url = item.url
        val media = MediaItem.Builder()
        if (asHls) {
            if (url.endsWith(".ts")) url = url.removeSuffix(".ts") + ".m3u8"
            media.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        // Mémoire tampon large : absorbe une baisse de connexion de 15 à 30 secondes sans couper l'image.
        val live = item.kind == Kind.LIVE
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (live) 20_000 else 30_000,
                60_000,
                2_500,
                5_000
            )
            .build()
        player = ExoPlayer.Builder(this).setMediaSourceFactory(sources).setLoadControl(loadControl).build().also {
            view.player = it
            applyQuality(it)
            it.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.height > 0) {
                        resolution.text = "Image reçue : ${videoSize.width} × ${videoSize.height}"
                        showBanner()
                    }
                }
                override fun onPlayerError(error: PlaybackException) = retryOrReport(error)
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        retries = 0
                        waitingNetwork = false
                    }
                    if (playbackState == Player.STATE_ENDED) ended()
                    buffering.visibility = if (playbackState == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                }
            })
            it.setMediaItem(media.setUri(url).build())
            if (at > 0) it.seekTo(at)
            it.prepare()
            it.playWhenReady = true
        }
    }

    /** Fin d'un épisode : on passe au suivant de la même série. */
    private fun ended() {
        val item = queue[position]
        if (item.kind == Kind.LIVE) return
        store.saveResume(item, 0L)
        val next = queue.getOrNull(position + 1)
        if (item.kind == Kind.SERIES && next != null && next.group == item.group) {
            handler.post { zap(1) }
        }
    }

    /** Nouvelles tentatives avec un délai croissant, en alternant le format d'origine et HLS. */
    private fun retryOrReport(error: PlaybackException) {
        val live = queue[position].kind == Kind.LIVE
        val limit = if (live) 10 else 4
        if (retries >= limit) {
            toast("Lecture impossible (${error.errorCodeName})")
            return
        }
        retries++
        buffering.text = "Reconnexion… (tentative $retries)"
        buffering.visibility = View.VISIBLE
        // Au-delà de 3 essais rapides, on attend que le réseau revienne plutôt que d'insister dans le vide.
        val noNetwork = connectivity?.activeNetwork == null
        if (live && (noNetwork || retries > 3)) {
            waitingNetwork = true
        }
        val delay = minOf(2000L * retries, 15_000L)
        handler.postDelayed(reconnect, delay)
    }

    private fun switchTo(newPosition: Int) {
        if (newPosition == position) { showBanner(); return }
        savePosition()
        player?.release()
        player = null
        position = newPosition
        prepareItem()
        play(resumeAt)
    }

    private fun zap(step: Int) = switchTo((position + step).mod(queue.size))

    private fun chooseQuality() {
        val choices = Quality.values()
        AlertDialog.Builder(this)
            .setTitle("Qualité")
            .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), quality.ordinal) { dialog, which ->
                dialog.dismiss()
                setQuality(choices[which])
            }
            .show()
    }

    /** Autre version de la chaîne si la liste en a une, sinon limite sur le flux en cours. */
    private fun setQuality(wanted: Quality) {
        quality = wanted
        store.put("quality", wanted.name)
        val other = Quality.sibling(queue, position, wanted)
        if (other >= 0 && other != position) {
            switchTo(other)
            return
        }
        player?.let { applyQuality(it) }
        toast(if (wanted == Quality.AUTO) "Qualité automatique" else "Qualité demandée : ${wanted.label} (si le flux la propose)")
        showBanner()
    }

    private fun applyQuality(target: ExoPlayer) {
        val builder = target.trackSelectionParameters.buildUpon()
        if (quality == Quality.AUTO) {
            builder.clearVideoSizeConstraints()
        } else {
            // Sans limite liée à l'écran : certaines TV 4K annoncent une interface en 1080p.
            builder.setMaxVideoSize(quality.width, quality.height).clearViewportSizeConstraints()
        }
        target.trackSelectionParameters = builder.build()
    }

    private fun nextFormat() {
        format = (format + 1) % 3
        val (mode, name) = when (format) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL to "Étiré"
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom"
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT to "Original"
        }
        view.resizeMode = mode
        toast("Format : $name")
    }

    private fun down(event: KeyEvent) = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (queue.isEmpty()) return super.dispatchKeyEvent(event)
        val live = queue[position].kind == Kind.LIVE
        val visible = controls.visibility == View.VISIBLE

        if (live && event.keyCode == KeyEvent.KEYCODE_CHANNEL_UP) { if (down(event)) zap(1); return true }
        if (live && event.keyCode == KeyEvent.KEYCODE_CHANNEL_DOWN) { if (down(event)) zap(-1); return true }
        if (event.keyCode == KeyEvent.KEYCODE_MENU) { if (down(event)) chooseQuality(); return true }
        if (event.keyCode == KeyEvent.KEYCODE_INFO) { if (down(event)) showBanner(); return true }

        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (visible && down(event)) { hideNow(); return true }
            return super.dispatchKeyEvent(event)
        }

        // Première pression : on affiche juste les commandes, sans agir dessus.
        if (!visible) {
            if (down(event)) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> if (live) zap(1)
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (live) zap(-1)
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (live) nextFormat()
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> showBanner()
                }
                if (controls.visibility != View.VISIBLE) showBanner()
            }
            return true
        }
        // Commandes déjà visibles : on laisse la télécommande naviguer entre les boutons.
        showBanner()
        return super.dispatchKeyEvent(event)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun clock(millis: Long): String {
        val s = millis / 1000
        return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    }

    companion object {
        private const val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        /** La liste affichée : permet de zapper sans la recopier dans l'Intent. */
        var queue: List<Item> = emptyList()
    }
}
