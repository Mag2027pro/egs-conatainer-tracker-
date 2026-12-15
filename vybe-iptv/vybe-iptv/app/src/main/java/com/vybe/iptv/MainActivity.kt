package com.vybe.iptv

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var store: Store
    private val io = Executors.newSingleThreadExecutor()
    private val cache = HashMap<Kind, List<Item>>()

    private var tab = 0                       // 0 TV, 1 Films, 2 Séries, 3 Favoris, 4 Récents
    private var section = 0                   // 0 Accueil, puis 1..5 = tab+1, 6 Source
    private var account = ""                  // fin d'abonnement Xtream
    private var category = ALL
    private var shown: List<Item> = emptyList()
    private var episodes: List<Item>? = null  // non nul quand une série est ouverte
    private var onHome = false
    private var request = 0                   // ignore les réponses devenues inutiles
    private var lastSeriesPosition = 0
    private var bannerItems: List<Item> = emptyList()
    private var bannerIndex = 0

    private lateinit var categories: ListView
    private lateinit var items: GridView
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var listPane: View
    private lateinit var dashboardPane: View
    private lateinit var bannerImage: ImageView
    private lateinit var bannerBadge: TextView
    private lateinit var bannerMeta: TextView
    private lateinit var bannerTitle: TextView
    private lateinit var bannerSynopsis: TextView
    private lateinit var bannerDots: LinearLayout
    private lateinit var shelvesColumn: LinearLayout
    private lateinit var tilesRow: LinearLayout
    private lateinit var searchBox: View
    private var currentBannerInfo: Tmdb.Info? = null
    private var nav: List<Button> = emptyList()
    private val handler = Handler(Looper.getMainLooper())
    private val rotateBanner = object : Runnable {
        override fun run() {
            if (bannerItems.size > 1) {
                bannerIndex = (bannerIndex + 1) % bannerItems.size
                showBannerItem(bannerIndex)
            }
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        if (store.type.isEmpty()) showSetup() else showHome()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    // ---------- Ajout de la source ----------

    private fun showSetup() {
        onHome = false
        request++
        val form = column(24)
        form.addView(Ui.text(this, "HADDAD IPTV", 30f, Ui.LIME))
        form.addView(Ui.text(this, "Ajoute ta liste de chaînes", 16f, Ui.GREY))

        val m3u = Ui.field(this, "Lien M3U / M3U8", store.get("m3u"))
        add(form, m3u)
        add(form, Ui.button(this, "Charger le lien") {
            var url = m3u.text.toString().trim()
            if (url.isNotEmpty() && "://" !in url) url = "http://$url"
            if (url.isEmpty()) toast("Entre un lien") else {
                store.put("m3u", url)
                if (!useAsXtream(url)) use("m3u")
            }
        })

        form.addView(Ui.text(this, "Xtream Codes", 18f, Ui.LIME).apply { setPadding(0, Ui.dp(context, 20), 0, 0) })
        val server = Ui.field(this, "Serveur (http://exemple.com:8080)", store.get("server"))
        val user = Ui.field(this, "Identifiant", store.get("user"))
        val pass = Ui.field(this, "Mot de passe", store.get("pass"), secret = true)
        add(form, server); add(form, user); add(form, pass)
        add(form, Ui.button(this, "Se connecter") {
            val s = server.text.toString().trim()
            val u = user.text.toString().trim()
            val p = pass.text.toString().trim()
            if (s.isEmpty() || u.isEmpty() || p.isEmpty()) toast("Remplis les trois champs") else {
                store.put("server", s); store.put("user", u); store.put("pass", p); use("xtream")
            }
        })

        add(form, Ui.button(this, "Ouvrir un fichier M3U (USB / mémoire)") { pickFile() })

        form.addView(Ui.text(this, "Affiches des films et séries", 18f, Ui.LIME).apply { setPadding(0, Ui.dp(context, 20), 0, 0) })
        form.addView(Ui.text(this, "Clé gratuite sur themoviedb.org (facultatif)", 13f, Ui.GREY))
        val tmdb = Ui.field(this, "Clé TMDB", store.get("tmdb"))
        add(form, tmdb)
        add(form, Ui.button(this, "Enregistrer la clé") {
            store.put("tmdb", tmdb.text.toString().trim())
            toast("Clé enregistrée")
        })

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(form) })
    }

    /** Un lien "get.php?username=...&password=..." est un compte Xtream : plus fiable par l'API. */
    private fun useAsXtream(link: String): Boolean {
        val uri = Uri.parse(link)
        val path = uri.path.orEmpty()
        if (!path.endsWith("/get.php")) return false
        val user = uri.getQueryParameter("username") ?: return false
        val pass = uri.getQueryParameter("password") ?: return false
        val server = "${uri.scheme}://${uri.encodedAuthority}${path.removeSuffix("/get.php")}"
        store.put("server", server); store.put("user", user); store.put("pass", pass)
        use("xtream")
        return true
    }

    private fun use(type: String) {
        if (type != store.type) store.clearLists()
        account = ""
        store.type = type
        cache.clear()
        showHome()
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        try {
            startActivityForResult(intent, PICK)
        } catch (e: ActivityNotFoundException) {
            toast("Aucun gestionnaire de fichiers sur cet appareil. Installes-en un ou utilise un lien.")
        }
    }

    @Deprecated("Suffisant pour une Activity simple")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || uri == null) return
        try {
            // Copie locale : la liste reste lisible même sans la clé USB.
            contentResolver.openInputStream(uri)!!.use { input ->
                File(filesDir, LOCAL).outputStream().use { input.copyTo(it) }
            }
            use("file")
        } catch (e: Exception) {
            toast("Lecture impossible : ${e.message}")
        }
    }

    // ---------- Accueil ----------

    private fun showHome() {
        onHome = true
        episodes = null
        val root = column(12)
        root.setBackgroundColor(Ui.BG)

        val bar = LinearLayout(this).apply { setGravity(Gravity.CENTER_VERTICAL) }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_app)
            scaleType = ImageView.ScaleType.FIT_START
        }
        bar.addView(logo, LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 40)))
        bar.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        bar.addView(Ui.button(this, "🔍") { toggleSearch() }, margins(wrap, wrap))
        bar.addView(Ui.button(this, "⚙") { showSetup() }, margins(wrap, wrap))
        root.addView(bar)

        search = Ui.field(this, "Rechercher…")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        searchBox = search
        search.visibility = View.GONE
        add(root, search)

        status = Ui.text(this, "", 14f, Ui.GREY).apply { setPadding(Ui.dp(context, 6), 0, 0, 0) }
        root.addView(status)

        val body = LinearLayout(this)
        body.addView(sidebar(), LinearLayout.LayoutParams(Ui.dp(this, 170), match))

        val content = FrameLayout(this)
        dashboardPane = buildDashboard()
        content.addView(dashboardPane, FrameLayout.LayoutParams(match, match))

        val listPanel = LinearLayout(this)
        categories = list()
        items = GridView(this).apply {
            selector = Ui.box(context, 0x22C6FF00, Ui.LIME)
            setDrawSelectorOnTop(true)
            isVerticalScrollBarEnabled = false
            verticalSpacing = Ui.dp(context, 6)
            horizontalSpacing = Ui.dp(context, 6)
        }
        listPanel.addView(categories, margins(0, match, 1f))
        listPanel.addView(items, margins(0, match, 2.5f))
        listPane = listPanel
        content.addView(listPanel, FrameLayout.LayoutParams(match, match))

        body.addView(content, LinearLayout.LayoutParams(0, match, 1f))
        root.addView(body, LinearLayout.LayoutParams(match, 0, 1f))

        categories.setOnItemClickListener { _, _, position, _ ->
            episodes = null
            category = categories.adapter.getItem(position) as String
            categories.setItemChecked(position, true)
            refresh()
        }
        items.setOnItemClickListener { _, _, position, _ -> open(position) }
        items.setOnItemLongClickListener { _, _, position, _ ->
            val added = store.toggleFavorite(shown[position])
            toast(if (added) "Ajouté aux favoris" else "Retiré des favoris")
            if (tab >= 3 && episodes == null) showCategories() else refresh()
            true
        }
        setContentView(root)
        showDashboard()
    }

    private fun toggleSearch() {
        searchBox.visibility = if (searchBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (searchBox.visibility == View.VISIBLE) search.requestFocus() else search.setText("")
    }

    /** Barre de gauche : Accueil, les sections habituelles, puis le changement de source. */
    private fun sidebar() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(android.graphics.Color.parseColor("#121212"))
        val p = Ui.dp(this@MainActivity, 8)
        setPadding(p, p, p, p)
        val entries = listOf(
            "🏠  Accueil" to { showDashboard() },
            "📡  En direct" to { openTab(0) },
            "🎬  Films" to { openTab(1) },
            "📺  Séries" to { openTab(2) },
            "★  Favoris" to { openTab(3) },
            "🕘  Récents" to { openTab(4) }
        )
        nav = entries.map { (label, action) ->
            Ui.button(this@MainActivity, label, action).also {
                it.gravity = Gravity.START
                addView(it, LinearLayout.LayoutParams(match, wrap).apply { val m = Ui.dp(context, 3); setMargins(m, m, m, m) })
            }
        } + Ui.button(this@MainActivity, "⚙  Source") { showSetup() }.also {
            it.gravity = Gravity.START
            addView(View(context), LinearLayout.LayoutParams(match, 0, 1f))
            addView(it, LinearLayout.LayoutParams(match, wrap))
        }
    }

    private fun highlight(index: Int) {
        section = index
        nav.forEachIndexed { i, b -> b.isSelected = i == index }
    }

    // ---------- Accueil (tableau de bord) ----------

    private fun buildDashboard(): View {
        val column = column(0)
        bannerImage = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val bannerBox = FrameLayout(this)
        bannerBox.setBackgroundColor(Ui.BG)
        bannerBox.addView(bannerImage, FrameLayout.LayoutParams(match, Ui.dp(this, 260)))

        val overlay = column(14)
        bannerBadge = Ui.text(this, "", 12f, Ui.CORAL).apply {
            background = Ui.box(this@MainActivity, 0x33FF6B5E, Ui.CORAL)
            val p = Ui.dp(this@MainActivity, 8)
            setPadding(p, p / 2, p, p / 2)
        }
        overlay.addView(bannerBadge, LinearLayout.LayoutParams(wrap, wrap))
        bannerTitle = Ui.text(this, "", 26f, Ui.LIME).apply {
            setPadding(0, Ui.dp(context, 8), 0, 0)
            setSingleLine()
        }
        overlay.addView(bannerTitle, LinearLayout.LayoutParams(match, wrap))
        bannerMeta = Ui.text(this, "", 13f, Ui.GREY)
        overlay.addView(bannerMeta, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = Ui.dp(this@MainActivity, 4)
        })
        bannerSynopsis = Ui.text(this, "", 13f, android.graphics.Color.WHITE).apply {
            maxLines = 2
            setPadding(0, Ui.dp(context, 6), 0, 0)
        }
        overlay.addView(bannerSynopsis, LinearLayout.LayoutParams(match, wrap))

        val buttons = LinearLayout(this)
        buttons.setPadding(0, Ui.dp(this, 12), 0, 0)
        buttons.addView(Ui.button(this, "▶  Lecture") {
            bannerItems.getOrNull(bannerIndex)?.let { openFromDashboard(it) }
        }.apply {
            setBackgroundColor(Ui.LIME); setTextColor(android.graphics.Color.BLACK)
        }, margins(wrap, wrap))
        buttons.addView(Ui.button(this, "ⓘ  Plus d'infos") {
            bannerItems.getOrNull(bannerIndex)?.let { showInfo(it) }
        }, margins(wrap, wrap))
        overlay.addView(buttons, LinearLayout.LayoutParams(wrap, wrap))

        bannerDots = LinearLayout(this)
        overlay.addView(bannerDots, LinearLayout.LayoutParams(wrap, wrap).apply {
            topMargin = Ui.dp(this@MainActivity, 10)
        })

        bannerBox.addView(overlay, FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM))
        column.addView(bannerBox, margins(match, wrap))

        shelvesColumn = column(0)
        column.addView(shelvesColumn)

        column.addView(Ui.text(this, "En direct maintenant", 18f, Ui.LIME).apply {
            setPadding(0, Ui.dp(context, 20), 0, Ui.dp(context, 6))
        })
        tilesRow = LinearLayout(this).apply {
            // Les tuiles passent à la ligne au lieu de déborder de l'écran.
            orientation = LinearLayout.VERTICAL
        }
        column.addView(tilesRow)

        return ScrollView(this).apply { addView(column) }
    }

    /** Une étagère par catégorie, comme les lignes des applications du commerce. */
    private fun shelf(title: String, data: List<Item>) {
        shelvesColumn.addView(Ui.text(this, title, 16f, android.graphics.Color.WHITE).apply {
            setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 6))
        })
        val row = LinearLayout(this)
        for (item in data.take(15)) {
            val view = card(true)
            val image = view.getChildAt(0) as ImageView
            val label = view.getChildAt(1) as TextView
            val meta = view.getChildAt(2) as TextView
            Images.load(image, item.logo)
            label.text = item.name
            applyTmdb(item, image) { info ->
                if (info != null) meta.text = listOfNotNull(
                    info.year.ifEmpty { null },
                    if (info.rating != "0.0") "★ ${info.rating}" else null
                ).joinToString("   ·   ")
            }
            view.setOnClickListener { openFromDashboard(item) }
            row.addView(view, LinearLayout.LayoutParams(Ui.dp(this, 130), wrap).apply {
                val m = Ui.dp(this@MainActivity, 4); setMargins(m, m, m, m)
            })
        }
        shelvesColumn.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, LinearLayout.LayoutParams(wrap, wrap))
        })
    }

    private fun showInfo(item: Item) {
        val info = currentBannerInfo
        val lines = mutableListOf<String>()
        lines += "Catégorie : ${item.group}"
        if (info != null) {
            if (info.year.isNotEmpty()) lines += "Année : ${info.year}"
            if (info.rating != "0.0") lines += "Note TMDB : ★ ${info.rating}"
            if (info.overview.isNotEmpty()) lines += "\n" + info.overview
        }
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton("Lecture") { _, _ -> openFromDashboard(item) }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun showDashboard() {
        highlight(0)
        episodes = null
        searchBox.visibility = View.GONE
        handler.removeCallbacks(rotateBanner)
        listPane.visibility = View.GONE
        dashboardPane.visibility = View.VISIBLE
        status.visibility = View.GONE
        ensureDashboardData { renderDashboard() }
    }

    private fun ensureDashboardData(onReady: () -> Unit) {
        val missing = Kind.values().firstOrNull { it !in cache }
        if (missing == null) { onReady(); return }
        val ticket = ++request
        status.visibility = View.VISIBLE
        status.text = "Chargement du tableau de bord…"
        background(ticket, { load(missing) }) { result ->
            cache.putAll(result)
            loadAccount()
            ensureDashboardData(onReady)
        }
    }

    private fun renderDashboard() {
        status.visibility = View.GONE
        val movies = cache[Kind.MOVIE].orEmpty()
        val series = cache[Kind.SERIES].orEmpty()
        val live = cache[Kind.LIVE].orEmpty()
        val featured = (movies.take(8) + series.take(8))
        bannerItems = featured.ifEmpty { live.take(5) }
        bannerIndex = 0
        if (bannerItems.isNotEmpty()) {
            showBannerItem(0)
            handler.postDelayed(rotateBanner, 5000)
        } else {
            bannerTitle.text = "Ajoute des chaînes pour voir ton tableau de bord"
        }

        shelvesColumn.removeAllViews()
        val byGroup = (movies + series).groupBy { it.group }.entries.sortedByDescending { it.value.size }
        for ((group, data) in byGroup.take(8)) shelf(group, data)

        tilesRow.removeAllViews()
        val palette = listOf("#8E44AD", "#E53935", "#2E7D32", "#EF6C00", "#1565C0", "#AD1457")
        val groups = live.groupingBy { it.group }.eachCount().entries.sortedByDescending { it.value }.take(6)
        var row: LinearLayout? = null
        groups.forEachIndexed { i, (group, count) ->
            if (i % 3 == 0) {
                row = LinearLayout(this)
                tilesRow.addView(row, margins(match, wrap))
            }
            val tile = Ui.text(this, "$group\n$count chaîne(s)", 14f).apply {
                setBackgroundColor(android.graphics.Color.parseColor(palette[i % palette.size]))
                val p = Ui.dp(this@MainActivity, 14)
                setPadding(p, p, p, p)
                setOnClickListener { openCategory(Kind.LIVE, group) }
            }
            row?.addView(tile, LinearLayout.LayoutParams(0, wrap, 1f).apply {
                val m = Ui.dp(this@MainActivity, 4); setMargins(m, m, m, m)
            })
        }
    }

    private fun showBannerItem(index: Int) {
        val item = bannerItems.getOrNull(index) ?: return
        Images.load(bannerImage, item.logo)
        bannerBadge.text = when (item.kind) { Kind.MOVIE -> "NOUVEAU FILM"; Kind.SERIES -> "SÉRIE"; else -> "EN DIRECT" }
        bannerTitle.text = item.name
        bannerMeta.text = item.group
        bannerSynopsis.text = ""
        currentBannerInfo = null
        applyTmdb(item, bannerImage) { info ->
            currentBannerInfo = info
            if (info != null) {
                bannerMeta.text = listOfNotNull(
                    info.year.ifEmpty { null },
                    if (info.rating != "0.0") "★ ${info.rating}" else null,
                    item.group
                ).joinToString("   ·   ")
                bannerSynopsis.text = info.overview
            }
        }
        bannerDots.removeAllViews()
        bannerItems.forEachIndexed { i, _ ->
            bannerDots.addView(Ui.text(this, "●", 10f, if (i == index) Ui.LIME else Ui.GREY), margins(wrap, wrap))
        }
    }

    private fun applyTmdb(item: Item, image: ImageView, onInfo: (Tmdb.Info?) -> Unit) {
        val key = store.get("tmdb")
        if (key.isEmpty() || item.kind == Kind.LIVE) { onInfo(null); return }
        val tag = item.key
        image.tag = tag
        TmdbCache.lookup(key, item.name, item.kind == Kind.SERIES) { info ->
            if (image.tag != tag) return@lookup
            if (info != null && info.poster.isNotEmpty()) Images.load(image, info.poster)
            onInfo(info)
        }
    }

    /** Un élément choisi depuis l'accueil : on rejoint sa section pour l'ouvrir normalement. */
    private fun openFromDashboard(item: Item) {
        val kind = item.kind
        openTab(if (kind == Kind.MOVIE) 1 else if (kind == Kind.SERIES) 2 else 0)
        val index = shown.indexOfFirst { it.key == item.key }
        if (index >= 0) open(index) else toast("Introuvable")
    }

    private fun openCategory(kind: Kind, group: String) {
        val tabIndex = when (kind) { Kind.LIVE -> 0; Kind.MOVIE -> 1; else -> 2 }
        openTab(tabIndex, group)
    }

    private fun openTab(index: Int, preset: String? = null) {
        tab = index
        episodes = null
        category = preset ?: ALL
        highlight(index + 1)
        handler.removeCallbacks(rotateBanner)
        listPane.visibility = View.VISIBLE
        dashboardPane.visibility = View.GONE
        status.visibility = View.VISIBLE
        val ticket = ++request
        if (index >= 3 || cache.containsKey(Kind.values()[index])) {
            showCategories()
            return
        }
        categories.adapter = null
        shown = emptyList()
        items.adapter = null
        status.text = "Chargement…"
        val kind = Kind.values()[index]
        background(ticket, { load(kind) }) { result ->
            cache.putAll(result)
            showCategories()
            loadAccount()
        }
    }

    /** Un serveur Xtream est lu onglet par onglet, une liste M3U en une seule fois. */
    private fun load(kind: Kind): Map<Kind, List<Item>> {
        if (store.type == "xtream") {
            val api = xtream()
            api.checkLogin()
            return mapOf(kind to api.load(kind))
        }
        val stream = if (store.type == "file") File(filesDir, LOCAL).inputStream() else Net.open(store.get("m3u"))
        val source = if (store.type == "m3u") store.get("m3u") else ""
        val all = stream.bufferedReader().use { M3uParser.parse(it, source) }
        if (all.isEmpty()) throw IllegalStateException("La liste ne contient aucune chaîne")
        return Kind.values().associateWith { k -> all.filter { it.kind == k } }
    }

    private fun source(): List<Item> = when (tab) {
        3 -> store.favorites.values.toList()
        4 -> store.recents.values.toList()
        else -> cache[Kind.values()[tab]].orEmpty()
    }

    private fun loadAccount() {
        if (store.type != "xtream" || account.isNotEmpty()) return
        io.execute {
            val date = runCatching { xtream().expiry() }.getOrDefault("")
            runOnUiThread {
                if (date.isNotEmpty() && onHome) {
                    account = "  ·  abonnement jusqu'au $date"
                    refresh()
                }
            }
        }
    }

    /** Au retour du lecteur, la liste des récents a changé. */
    override fun onRestart() {
        super.onRestart()
        if (onHome && tab == 4 && episodes == null) showCategories()
    }

    private fun showCategories() {
        val all = source()
        val counts = all.groupingBy { it.group }.eachCount()
        val names = listOf(ALL) + all.map { it.group }.distinct()
        if (category !in names) category = ALL
        categories.adapter = rows(names) { "$it  (${if (it == ALL) all.size else counts[it] ?: 0})" }
        categories.setItemChecked(names.indexOf(category), true)
        refresh()
    }

    private fun refresh() {
        if (!onHome) return
        val query = search.text.toString().trim()
        val open = episodes
        val base = open ?: source()
        shown = base.filter {
            (open != null || category == ALL || it.group == category) &&
                (query.isEmpty() || it.name.contains(query, ignoreCase = true))
        }
        val position = items.firstVisiblePosition
        // Affiches en grille pour les films et les séries, lignes pour le reste.
        val posters = open == null && (tab == 1 || tab == 2)
        items.numColumns = if (posters) 5 else 1
        items.adapter = cards(shown, posters)
        items.setSelection(position)
        status.text = "${shown.size} élément(s)  ·  appui long sur OK = favori$account"
    }

    private fun open(position: Int) {
        val item = shown[position]
        if (item.seriesId.isNotEmpty()) {
            lastSeriesPosition = position
            val ticket = ++request
            status.text = "Chargement des épisodes…"
            background(ticket, { xtream().episodes(item) }) {
                episodes = it
                search.setText("")
                refresh()
                items.setSelection(0)
                items.requestFocus()
            }
            return
        }
        PlayerActivity.queue = shown
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("position", position))
    }

    @Deprecated("Suffisant pour une Activity simple")
    override fun onBackPressed() {
        when {
            onHome && episodes != null -> {
                request++
                episodes = null
                refresh()
                items.setSelection(lastSeriesPosition)
            }
            !onHome && store.type.isNotEmpty() -> showHome()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------- Outils ----------

    private fun xtream() = Xtream(store.get("server"), store.get("user"), store.get("pass"))

    private fun <T> background(ticket: Int, work: () -> T, done: (T) -> Unit) {
        io.execute {
            val result = runCatching(work)
            runOnUiThread {
                if (ticket != request || isFinishing) return@runOnUiThread
                result.onSuccess(done).onFailure {
                    status.text = "Erreur"
                    AlertDialog.Builder(this)
                        .setTitle("Chargement impossible")
                        .setMessage(it.message ?: it.javaClass.simpleName)
                        .setPositiveButton("Réessayer") { _, _ -> openTab(tab) }
                        .setNegativeButton("Changer de source") { _, _ -> showSetup() }
                        .show()
                }
            }
        }
    }

    private fun <T> rows(data: List<T>, label: (T) -> String) =
        object : ArrayAdapter<T>(this, 0, data) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView as? TextView ?: Ui.text(context, "", 16f).apply {
                    setPadding(Ui.dp(context, 16), Ui.dp(context, 12), Ui.dp(context, 16), Ui.dp(context, 12))
                    setSingleLine()
                    setBackgroundResource(android.R.color.transparent)
                }
                view.text = label(data[position])
                val checked = (parent as ListView).isItemChecked(position)
                view.setTextColor(if (checked) Ui.LIME else android.graphics.Color.WHITE)
                return view
            }
        }

    private fun cards(data: List<Item>, posters: Boolean) =
        object : ArrayAdapter<Item>(this, 0, data) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView as? LinearLayout ?: card(posters)
                val item = data[position]
                val image = view.getChildAt(if (posters) 0 else 1) as ImageView
                val label = view.getChildAt(if (posters) 1 else 2) as TextView
                Images.load(image, item.logo)
                label.text = (if (item.key in store.favorites) "★  " else "") + item.name
                if (!posters) (view.getChildAt(0) as TextView).text = "%02d".format(position + 1)

                val meta = view.getChildAt(if (posters) 2 else -1) as? TextView
                val key = store.get("tmdb")
                if (meta != null) {
                    meta.text = ""
                    meta.tag = item.key
                    if (key.isNotEmpty() && item.kind != Kind.LIVE) {
                        TmdbCache.lookup(key, item.name, item.kind == Kind.SERIES) { info ->
                            if (meta.tag != item.key) return@lookup
                            if (info != null) {
                                if (info.poster.isNotEmpty()) Images.load(image, info.poster)
                                if (info.year.isNotEmpty() || info.rating != "0.0")
                                    meta.text = listOfNotNull(
                                        info.year.ifEmpty { null },
                                        if (info.rating != "0.0") "★ ${info.rating}" else null
                                    ).joinToString("   ·   ")
                            }
                        }
                    }
                }
                return view
            }
        }

    private fun card(posters: Boolean) = LinearLayout(this).apply {
        val context = this@MainActivity
        orientation = if (posters) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        setGravity(Gravity.CENTER_VERTICAL)
        background = Ui.box(context, Ui.CARD)
        val p = Ui.dp(context, 6)
        setPadding(p, p, p, p)
        val number = Ui.text(context, "", 14f, Ui.GREY).apply { setPadding(0, 0, Ui.dp(context, 10), 0) }
        val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val label = Ui.text(context, "", if (posters) 13f else 16f).apply {
            setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 4), 0)
            if (posters) setLines(2) else setSingleLine()
        }
        if (posters) {
            val meta = Ui.text(context, "", 12f, Ui.LIME)
            addView(image, LinearLayout.LayoutParams(match, Ui.dp(context, 150)))
            addView(label, LinearLayout.LayoutParams(match, wrap))
            addView(meta, LinearLayout.LayoutParams(match, wrap))
        } else {
            addView(number, LinearLayout.LayoutParams(Ui.dp(context, 28), wrap))
            addView(image, LinearLayout.LayoutParams(Ui.dp(context, 56), Ui.dp(context, 36)))
            addView(label, LinearLayout.LayoutParams(0, wrap, 1f))
        }
    }

    private fun list() = ListView(this).apply {
        choiceMode = ListView.CHOICE_MODE_SINGLE
        divider = null
        selector = Ui.box(context, 0x22C6FF00, Ui.LIME)
        isVerticalScrollBarEnabled = false
    }

    private fun column(padding: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(context, padding)
        setPadding(p, p, p, p)
    }

    private fun margins(w: Int, h: Int, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply {
            val m = Ui.dp(this@MainActivity, 4)
            setMargins(m, m, m, m)
        }

    private fun add(parent: LinearLayout, view: View) = parent.addView(view, margins(match, wrap))

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    companion object {
        private const val ALL = "Tout"
        private const val LOCAL = "liste.m3u"
        private const val PICK = 1
        private const val match = ViewGroup.LayoutParams.MATCH_PARENT
        private const val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
