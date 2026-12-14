package com.kunming.powerline.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kunming.powerline.data.local.AppDatabase
import com.kunming.powerline.data.local.entity.FavoriteEntity
import com.kunming.powerline.data.local.entity.ImportBatchEntity
import com.kunming.powerline.data.local.entity.CableEntity
import com.kunming.powerline.data.local.entity.CameraEntity
import com.kunming.powerline.data.local.entity.CrossingEntity
import com.kunming.powerline.data.local.entity.DangerLayerEntity
import com.kunming.powerline.data.local.entity.DangerPointEntity
import com.kunming.powerline.data.local.entity.GuardianEntity
import com.kunming.powerline.data.local.entity.LineEntity
import com.kunming.powerline.data.local.entity.TakeoffPointEntity
import com.kunming.powerline.data.local.entity.TowerEntity
import android.net.Uri
import android.provider.OpenableColumns
import com.kunming.powerline.data.local.entity.OnlineMapEntity
import com.kunming.powerline.data.remote.model.DatasetBundleDto
import com.kunming.powerline.data.remote.model.DatasetMetaDto
import com.kunming.powerline.data.remote.model.ServerFileDto
import com.kunming.powerline.data.remote.model.ServerFileKind
import com.kunming.powerline.data.repository.CustomMapSourceRepository
import com.kunming.powerline.data.repository.DataSyncRepository
import com.kunming.powerline.data.repository.ServerFileRepository
import com.kunming.powerline.ui.map.CustomSourceSpec
import com.kunming.powerline.data.location.AmapLocationClient
import com.kunming.powerline.data.location.FixLocation
import com.kunming.powerline.data.parser.ImportLine
import com.kunming.powerline.data.parser.ParseResult
import com.kunming.powerline.data.parser.DangerImporter
import com.kunming.powerline.data.parser.ServerImportNaming
import com.kunming.powerline.data.prefs.ServerAddresses
import com.kunming.powerline.data.prefs.ServerConfig
import com.kunming.powerline.data.prefs.SettingsStore
import com.kunming.powerline.data.repository.BatchRepository
import com.kunming.powerline.data.repository.LineRepository
import com.kunming.powerline.data.repository.PointRepository
import com.kunming.powerline.data.repository.ValidationIssue
import com.kunming.powerline.ui.layer.MapLayer
import com.kunming.powerline.ui.map.BasemapType
import com.kunming.powerline.util.DangerFilter
import com.kunming.powerline.util.GeoUtils
import com.kunming.powerline.util.GlobalSearch
import com.kunming.powerline.util.MapPointKind
import com.kunming.powerline.util.MapPointTypes
import com.kunming.powerline.util.SearchRecord
import com.kunming.powerline.util.VoltagePalette
import com.kunming.powerline.ui.map.ThematicLabels
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.maplibre.geojson.Point
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * 搜索结果
 */
data class SearchHit(
    val title: String,
    val subtitle: String,
    val lon: Double,
    val lat: Double,
    val kind: String,
    val refId: String? = null,
    val zoom: Double = 16.0
)

/**
 * 主界面 ViewModel：图层状态、搜索结果、定位、导入、统计
 */
@HiltViewModel
class MapViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lineRepo: LineRepository,
    private val pointRepo: PointRepository,
    private val batchRepo: BatchRepository,
    private val overlayRepo: com.kunming.powerline.data.repository.OverlayRepository,
    private val thematicRepo: com.kunming.powerline.data.repository.ThematicRepository,
    private val photoRepo: com.kunming.powerline.data.repository.PhotoRepository,
    private val settings: SettingsStore,
    private val amap: AmapLocationClient,
    private val serverConfig: ServerConfig,
    val excelParser: com.kunming.powerline.data.parser.ExcelParser,
    val templateGenerator: com.kunming.powerline.data.parser.TemplateGenerator,
    val geoParser: com.kunming.powerline.data.parser.GeoFileParser,
    val pmsRepository: com.kunming.powerline.data.remote.PmsRepository,
    val lineRepository: LineRepository,
    val offlineStore: com.kunming.powerline.data.offline.OfflineTileStore,
    val tileDownloader: com.kunming.powerline.data.offline.TileDownloader,
    val compass: com.kunming.powerline.data.sensor.CompassSensor,
    private val db: AppDatabase,
    private val customMapRepo: CustomMapSourceRepository,
    private val dataSync: DataSyncRepository,
    private val serverFiles: ServerFileRepository,
    val dangerImporter: DangerImporter
) : ViewModel() {

    // ---------------- 数据流 ----------------
    val lines = lineRepo.lines.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val towers = lineRepo.towers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cables = lineRepo.cables.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val stat = lineRepo.stat.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0 to 0)

    val favorites = pointRepo.favorites.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val takeoffs = pointRepo.takeoffs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cameras = pointRepo.cameras.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val guardians = pointRepo.guardians.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val dangers = pointRepo.dangers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    /** 1.6.4：危险点图层（一个 CSV 报告 = 一个图层） */
    val dangerLayers: StateFlow<List<DangerLayerEntity>> =
        pointRepo.dangerLayers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val crossings = pointRepo.crossings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val overlays = overlayRepo.overlays.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val photos = photoRepo.photos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batches = batchRepo.batches.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val thematicLayers = thematicRepo.layers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val thematicFeatures = thematicRepo.features.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---------------- UI 状态 ----------------
    private val _layerState = MutableStateFlow<Map<String, Boolean>>(
        MapLayer.entries.associate { it.id to it.defaultOn }
    )
    val layerState: StateFlow<Map<String, Boolean>> = _layerState.asStateFlow()

    private val _basemap = MutableStateFlow(BasemapType.YN_SATELLITE)
    val basemap: StateFlow<BasemapType> = _basemap.asStateFlow()

    private val _textSize = MutableStateFlow(11f)
    val textSize: StateFlow<Float> = _textSize.asStateFlow()

    /** 名称（线路名 / 区域名 / 杆塔号）开始显示的缩放级别，低于该级别不渲染文字以免卡顿 */
    private val _labelZoom = MutableStateFlow(11f)
    val labelZoom: StateFlow<Float> = _labelZoom.asStateFlow()

    private val _voltageFilter = MutableStateFlow(setOf(500, 220, 110, 35))
    val voltageFilter: StateFlow<Set<Int>> = _voltageFilter.asStateFlow()

    /** 1.6.4：被单独隐藏的线路 id（电压筛选之外的第二层控制） */
    private val _hiddenLines = MutableStateFlow<Set<String>>(emptySet())
    val hiddenLineIds: StateFlow<Set<String>> = _hiddenLines.asStateFlow()

    /** 1.6.4：危险点显示筛选（净空距离范围 + 植被/地物类型） */
    private val _dangerFilter = MutableStateFlow(DangerFilter())
    val dangerFilter: StateFlow<DangerFilter> = _dangerFilter.asStateFlow()

    private val _searchHits = MutableStateFlow<List<SearchHit>>(emptyList())
    val searchHits: StateFlow<List<SearchHit>> = _searchHits.asStateFlow()

    private val _selectedTower = MutableStateFlow<TowerEntity?>(null)
    val selectedTower: StateFlow<TowerEntity?> = _selectedTower.asStateFlow()

    private val _searchTarget = MutableStateFlow<SearchHit?>(null)
    val searchTarget: StateFlow<SearchHit?> = _searchTarget.asStateFlow()

    private val _myLocation = MutableStateFlow<FixLocation?>(null)
    val myLocation: StateFlow<FixLocation?> = _myLocation.asStateFlow()

    private val _statusBar = MutableStateFlow("")
    val statusBar: StateFlow<String> = _statusBar.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _layerVersion = MutableStateFlow(0L)
    /** 数据版本号变化 -> 通知地图重绘 */
    val layerVersion: StateFlow<Long> = _layerVersion.asStateFlow()

    private val _lastBatch = MutableStateFlow<ImportBatchEntity?>(null)
    val lastBatch: StateFlow<ImportBatchEntity?> = _lastBatch.asStateFlow()

    // ---------------- 服务器地址（运行时可改，无需重新打包） ----------------
    val serverAddresses: StateFlow<ServerAddresses> = serverConfig.state

    // ---------------- 1.2.0：自定义地图源 / 数据同步 ----------------
    /** 自定义地图源原始记录（管理页用） */
    val customMapSources: StateFlow<List<OnlineMapEntity>> = customMapRepo.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 已启用且可直接渲染的自定义源规格（地图用） */
    val customSourceSpecs: StateFlow<List<CustomSourceSpec>> = customMapRepo.specs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveServerAddresses(a: ServerAddresses, onDone: (String) -> Unit) {
        viewModelScope.launch {
            serverConfig.save(a)
            onDone("服务器地址已保存，立即生效")
        }
    }

    fun resetServerAddresses(onDone: (String) -> Unit) {
        viewModelScope.launch {
            serverConfig.reset()
            onDone("已恢复为打包时的默认地址")
        }
    }

    /**
     * 探测 NAS 的 /health。
     * 新版 NAS 服务会在响应里返回 urls 推荐配置，App 可直接采用。
     * 返回：是否成功、提示文本、服务端推荐地址（旧版服务则为 null）。
     */
    fun testServer(base: String, onResult: (Boolean, String, ServerAddresses?) -> Unit) {
        val root = ServerAddresses.normalize(base)
        if (root.isEmpty()) {
            onResult(false, "请先填写服务器地址", null)
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(6, TimeUnit.SECONDS)
                        .readTimeout(8, TimeUnit.SECONDS)
                        .build()
                    val req = Request.Builder().url(root.trimEnd('/') + "/health").build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val o = JSONObject(resp.body?.string().orEmpty())
                        val info = "连接成功 · ${o.optString("service", "未知服务")} " +
                            "v${o.optString("version", "?")}\n" +
                            "台账 ${o.optInt("pmsLines")} 条线路 / " +
                            "${o.optInt("pmsTowers")} 基杆塔 · 瓦片 ${o.optInt("tiles")} 张"
                        val rec = o.optJSONObject("urls")?.let { u ->
                            ServerAddresses(
                                pmsBase = u.optString("pmsBase").ifBlank { root },
                                // NAS 配了 nginx 8090 时优先用高性能瓦片地址
                                tileServer = u.optString("tileServerNginx")
                                    .ifBlank { u.optString("tileServer") }
                            )
                        }
                        info to rec
                    }
                }
            }
            result.fold(
                onSuccess = { (info, rec) -> onResult(true, info, rec) },
                onFailure = { e ->
                    onResult(
                        false,
                        "连接失败：${e.message ?: "未知错误"}\n请检查 IP / 端口 / 防火墙，手机需与 NAS 在同一网络",
                        null
                    )
                }
            )
        }
    }

    init {
        viewModelScope.launch {
            settings.basemap.collect { name ->
                BasemapType.entries.firstOrNull { it.name == name }?.let { _basemap.value = it }
            }
        }
        viewModelScope.launch {
            settings.textSize.collect { _textSize.value = it }
        }
        viewModelScope.launch {
            settings.labelZoom.collect { _labelZoom.value = it }
        }
        viewModelScope.launch {
            settings.layerState.collect { raw ->
                if (raw.isNotBlank()) {
                    val map = _layerState.value.toMutableMap()
                    raw.split(",").forEach { kv ->
                        val p = kv.split("=")
                        if (p.size == 2) map[p[0]] = p[1] == "1"
                    }
                    _layerState.value = map
                }
            }
        }
        viewModelScope.launch {
            settings.voltageFilter.collect { raw ->
                val set = raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                if (set.isNotEmpty()) _voltageFilter.value = set
            }
        }
        viewModelScope.launch {
            settings.hiddenLines.collect { raw ->
                _hiddenLines.value = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }
        }
        // 实时统计状态栏
        viewModelScope.launch {
            combine(myLocation, stat) { loc, s -> Triple(loc, s.first, s.second) }.collect { (loc, l, c) ->
                _statusBar.value = buildString {
                    append("$l 条线路 / $c 条电缆")
                    if (loc != null) {
                        append("  ·  ")
                        append(String.format("经度 %.5f, 纬度 %.5f, 精度 %.0fm", loc.lon, loc.lat, loc.accuracy))
                    }
                }
            }
        }
        // 数据变更触发重绘
        viewModelScope.launch {
            combine(
                lines, towers, cables, favorites, takeoffs, cameras, guardians,
                dangers, crossings, dangerLayers
            ) { _ -> }
                .collect { _layerVersion.value = System.currentTimeMillis() }
        }
        // 定位数据（真实 GPS）
        viewModelScope.launch {
            amap.locations.collect {
                _myLocation.value = it
                // 罗盘不可用/未出数时，用 GPS 行进方向兜底（静止时不动）
                if (!_compassActive && it.speed > 0.6f) {
                    _heading.value = ((it.bearing % 360f) + 360f) % 360f
                }
            }
        }
        viewModelScope.launch {
            amap.errors.collect { _messages.emit(it) }
        }
    }

    // ------------------------------------------------------------------
    // 图层
    // ------------------------------------------------------------------
    fun toggleLayer(layer: MapLayer) {
        val map = _layerState.value.toMutableMap()
        map[layer.id] = !(map[layer.id] ?: true)
        _layerState.value = map
        viewModelScope.launch {
            settings.setLayerState(map.entries.joinToString(",") { "${it.key}=${if (it.value) 1 else 0}" })
        }
        _layerVersion.value = System.currentTimeMillis()
    }

    fun isLayerOn(layer: MapLayer): Boolean = _layerState.value[layer.id] ?: true

    fun setBasemap(type: BasemapType) {
        _basemap.value = type
        viewModelScope.launch { settings.setBasemap(type.name) }
    }

    fun setTextSize(sp: Float) {
        _textSize.value = sp
        viewModelScope.launch { settings.setTextSize(sp) }
    }

    /** 名称显示的缩放阈值（6~17），到该级别才绘制线路名/区域名/杆塔号 */
    fun setLabelZoom(z: Float) {
        val v = z.coerceIn(6f, 17f)
        _labelZoom.value = v
        viewModelScope.launch { settings.setLabelZoom(v) }
        _layerVersion.value = System.currentTimeMillis()
    }

    fun toggleVoltage(level: Int) {
        val cur = _voltageFilter.value.toMutableSet()
        if (cur.contains(level)) cur.remove(level) else cur.add(level)
        if (cur.isEmpty()) cur.add(level)
        _voltageFilter.value = cur
        viewModelScope.launch { settings.setVoltageFilter(cur.joinToString(",")) }
        _layerVersion.value = System.currentTimeMillis()
    }

    fun setVoltageFilter(set: Set<Int>) {
        val v = if (set.isEmpty()) emptySet() else set
        _voltageFilter.value = v
        viewModelScope.launch { settings.setVoltageFilter(v.joinToString(",")) }
        _layerVersion.value = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------
    // 单条线路显隐（1.6.4）
    // ------------------------------------------------------------------
    /** 切换一条线路的显示 / 隐藏（连带其杆塔，持久化到设置） */
    fun toggleLineVisible(lineId: String) {
        val cur = _hiddenLines.value.toMutableSet()
        if (!cur.remove(lineId)) cur.add(lineId)
        applyHiddenLines(cur)
    }

    fun setLineVisible(lineId: String, visible: Boolean) {
        val cur = _hiddenLines.value.toMutableSet()
        if (visible) cur.remove(lineId) else cur.add(lineId)
        applyHiddenLines(cur)
    }

    /** 全部显示 / 全部隐藏 */
    fun setAllLinesVisible(visible: Boolean) {
        applyHiddenLines(if (visible) emptySet() else lines.value.map { it.id }.toSet())
    }

    fun isLineVisible(lineId: String): Boolean = lineId !in _hiddenLines.value

    private fun applyHiddenLines(next: Set<String>) {
        _hiddenLines.value = next
        viewModelScope.launch { settings.setHiddenLines(next.joinToString(",")) }
        _layerVersion.value = System.currentTimeMillis()
    }

    /** 删除单条线路（连带杆塔） */
    fun deleteLine(lineId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            lineRepo.deleteLine(lineId)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 1.4.0 批量删除勾选的线路（连带各自杆塔） */
    fun deleteLines(ids: Collection<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            ids.forEach { lineRepo.deleteLine(it) }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已删除 ${ids.size} 条线路及关联杆塔")
        }
    }

    // ------------------------------------------------------------------
    // 定位
    // ------------------------------------------------------------------
    /** 是否开启持续定位（实时位置点） */
    private val _tracking = MutableStateFlow(false)
    val tracking: StateFlow<Boolean> = _tracking.asStateFlow()

    /** 是否跟随（地图随位置移动 / 朝设备方向旋转） */
    private val _followMode = MutableStateFlow(false)
    val followMode: StateFlow<Boolean> = _followMode.asStateFlow()

    /** 设备朝向（罗盘，度，0=北）；罗盘不可用时回退为 GPS 行进方向 */
    private val _heading = MutableStateFlow(0f)
    val heading: StateFlow<Float> = _heading.asStateFlow()

    private var headingJob: Job? = null

    /** 罗盘是否已产出有效方位（用于 GPS 方向兜底判断） */
    private var _compassActive = false

    /**
     * 启动持续定位：打开软件即调用，intervalMs 默认 2s 足够画实时位置。
     * 已在运行时不会重复启动。
     */
    fun startTracking(intervalMs: Long = 2000L) {
        if (amap.isRunning()) {
            _tracking.value = true
            return
        }
        val ok = amap.start(intervalMs = intervalMs, highAccuracy = true, once = false)
        _tracking.value = ok
        if (!ok) {
            viewModelScope.launch { _messages.emit("定位启动失败，请检查定位权限与高德 Key") }
            return
        }
        startHeading()
    }

    fun stopTracking() {
        amap.stop()
        _tracking.value = false
        _followMode.value = false
        headingJob?.cancel()
        headingJob = null
    }

    fun setFollowMode(on: Boolean) {
        _followMode.value = on
        if (on && !_tracking.value) startTracking()
    }

    fun toggleFollowMode() = setFollowMode(!_followMode.value)

    /** 订阅罗盘方位角作为设备朝向（比 GPS bearing 更实时，静止时也有效） */
    private fun startHeading() {
        headingJob?.cancel()
        headingJob = viewModelScope.launch {
            var last = Float.NaN
            compass.azimuthFlow(
                trueNorth = { false },
                location = { _myLocation.value?.let { it.lon to it.lat } }
            ).collect { az ->
                val loc = _myLocation.value
                // GPS 行进方向优先（走路/开车时更准），静止时用罗盘
                val target = if (loc != null && loc.speed > 1.2f) {
                    ((loc.bearing % 360f) + 360f) % 360f
                } else {
                    ((az % 360f) + 360f) % 360f
                }
                // 节流：方位变化 < 3° 不推送，避免高频重组与地图抖动
                _compassActive = true
                if (last.isNaN() || kotlin.math.abs(((target - last + 540f) % 360f) - 180f) >= 3f) {
                    _heading.value = target
                    last = target
                }
            }
        }
    }

    fun locateOnce(onFix: (FixLocation) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = "正在定位…"
            val ok = withContext(Dispatchers.Main) { amap.start(intervalMs = 2000, highAccuracy = true, once = true) }
            if (!ok) {
                _busy.value = null
                _messages.emit("定位启动失败，请检查定位权限与高德 Key")
                return@launch
            }
            val fix = kotlinx.coroutines.withTimeoutOrNull(15000L) {
                amap.locations.first()
            }
            _busy.value = null
            if (fix != null) {
                _myLocation.value = fix
                _statusBar.value = String.format(
                    "经度 %.5f, 纬度 %.5f, 精度 %.0fm", fix.lon, fix.lat, fix.accuracy
                )
                onFix(fix)
            } else {
                _messages.emit("定位超时，请到室外或检查 GPS 信号")
            }
        }
    }

    // ------------------------------------------------------------------
    // 搜索（1.6.3：默认全局检索所有图层 + 8 种快捷语法）
    // ------------------------------------------------------------------
    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) {
            _searchHits.value = emptyList()
            return
        }
        viewModelScope.launch {
            val hits = withContext(Dispatchers.IO) { doSearch(q) }
            _searchHits.value = hits
            if (hits.isEmpty()) _messages.emit("未找到与「$q」相关的结果")
        }
    }

    private suspend fun doSearch(q: String): List<SearchHit> {
        val hits = mutableListOf<SearchHit>()
        val parts = q.split(Regex("[,，;；\\s]+"))
        val head = parts.firstOrNull()?.lowercase() ?: ""

        // 1. 经纬度跳转："103.0232 25.2203"
        if (parts.size >= 2) {
            val coord = GeoUtils.parseCoordinatePair(parts[0], parts[1])
            if (coord != null) {
                hits.add(
                    SearchHit(
                        title = "坐标定位",
                        subtitle = String.format("%.6f, %.6f", coord.first, coord.second),
                        lon = coord.first, lat = coord.second, kind = "coord", zoom = 16.0
                    )
                )
                return hits
            }
        }

        // 2. 前缀指令
        when {
            q.startsWith("照片") -> {
                val kw = q.removePrefix("照片").trim()
                db.photoDao().searchByKeyword(kw.ifBlank { "" }).forEach { p ->
                    val t = p.towerId?.let { db.towerDao().getById(it) }
                    hits.add(
                        SearchHit(
                            title = "照片 ${p.keywords.ifBlank { p.filePath.substringAfterLast('/') }}",
                            subtitle = t?.let { "杆塔 ${it.towerNumber}" } ?: "未挂接杆塔",
                            lon = p.lon ?: t?.lon ?: 0.0, lat = p.lat ?: t?.lat ?: 0.0,
                            kind = "photo", refId = p.id, zoom = 17.0
                        )
                    )
                }
                return hits
            }
            q.startsWith("起飞点") -> {
                val kw = q.removePrefix("起飞点").trim()
                pointRepo.takeoffsOnce().filter { kw.isBlank() || it.name.contains(kw) }.forEach { t ->
                    hits.add(SearchHit(t.name, "起飞点 · 海拔 ${t.altitude ?: "—"}m", t.lon, t.lat, "takeoff", t.id, 17.0))
                }
                return hits
            }
            q.startsWith("视频") -> {
                val kw = q.removePrefix("视频").trim()
                pointRepo.camerasOnce().filter { kw.isBlank() || it.name.contains(kw) }.forEach { c ->
                    hits.add(SearchHit(c.name, "视频监控 · ${c.status}", c.lon, c.lat, "camera", c.id, 17.0))
                }
                return hits
            }
            q.startsWith("护线员") -> {
                val kw = q.removePrefix("护线员").trim()
                pointRepo.guardiansOnce().filter { kw.isBlank() || it.name.contains(kw) }.forEach { g ->
                    if (g.lastLon != null && g.lastLat != null) {
                        hits.add(
                            SearchHit(
                                g.name, "护线员 · ${g.responsibilitySection ?: "未设置责任段"}",
                                g.lastLon, g.lastLat, "guardian", g.id, 16.0
                            )
                        )
                    } else {
                        hits.add(SearchHit(g.name, "护线员 · 暂无位置", 0.0, 0.0, "guardian-offline", g.id, 16.0))
                    }
                }
                return hits
            }
            q.startsWith("杆塔") -> {
                val kw = q.removePrefix("杆塔").trim()
                db.towerDao().fuzzySearch(kw).forEach { t ->
                    val ln = db.lineDao().getById(t.lineId)?.name ?: ""
                    hits.add(SearchHit("$ln ${t.towerNumber}", "杆塔 · ${ln}", t.lon, t.lat, "tower", t.id, 17.0))
                }
                return hits
            }
        }

        // 3. 杆塔精确："220kV 某甲线 12"（最后一段为数字）
        if (parts.size >= 2 && parts.last().matches(Regex("""\d+[A-Za-z0-9\-]*"""))) {
            val towerNo = parts.last()
            val lineName = parts.dropLast(1).joinToString(" ")
            val line = db.lineDao().getAll().firstOrNull {
                it.name.replace(" ", "").contains(lineName.replace(" ", "")) ||
                    lineName.replace(" ", "").contains(it.name.replace(" ", ""))
            }
            if (line != null) {
                val t = db.towerDao().findByNumber(line.id, towerNo)
                if (t != null) {
                    hits.add(SearchHit("${line.name} $towerNo", "杆塔 · 精确匹配", t.lon, t.lat, "tower", t.id, 17.5))
                    return hits
                }
            }
        }

        // 4. 全局搜索：覆盖所有图层的数据（1.6.3）
        return GlobalSearch.match(q, collectSearchRecords())
    }

    /**
     * 把全部图层数据拍平成统一的检索记录（1.6.3）。
     *
     * 覆盖：架空线路、杆塔、电缆、6 类业务点位、现场照片、自定义标注、
     * 专题图层、专题要素（KML/KMZ/GPX/SHP/GeoJSON 导入的区域边界与要素）、导入批次。
     * 只读取 ViewModel 已订阅的 StateFlow 快照，运行在 IO 线程。
     */
    private fun collectSearchRecords(): List<SearchRecord> {
        val out = mutableListOf<SearchRecord>()
        val lineById = lines.value.associateBy { it.id }
        val towersByLine = towers.value.groupBy { it.lineId }

        // 架空线路
        lines.value.forEach { l ->
            val ts = towersByLine[l.id].orEmpty().sortedBy { it.seq }
            val first = ts.firstOrNull()
            val geo = GlobalSearch.firstCoordinate(l.geometryGeojson)
            val vLabel = VoltagePalette.labelOf(l.voltageLevel)
            out += SearchRecord(
                title = l.name,
                subtitle = "线路 · $vLabel · ${ts.size} 基杆塔",
                lon = first?.lon ?: geo?.first,
                lat = first?.lat ?: geo?.second,
                kind = "line", refId = l.id, zoom = 13.0, priority = 0,
                keywords = listOf(l.name, l.startStation, l.endStation, l.remark,
                    vLabel, "${l.voltageLevel}kV")
            )
        }

        // 电缆（从几何里取首坐标，不再一律 0,0）
        cables.value.forEach { c ->
            val p = GlobalSearch.firstCoordinate(c.geometryGeojson)
            out += SearchRecord(
                title = c.name,
                subtitle = "电缆 · ${VoltagePalette.labelOf(c.voltageLevel)}",
                lon = p?.first, lat = p?.second,
                kind = "cable", refId = c.id, zoom = 14.0, priority = 5,
                keywords = listOf(c.name, c.startNode, c.endNode, c.remark,
                    "${c.voltageLevel}kV")
            )
        }

        // 杆塔
        towers.value.forEach { t ->
            val ln = lineById[t.lineId]?.name.orEmpty()
            out += SearchRecord(
                title = "$ln ${t.towerNumber}".trim(),
                subtitle = "杆塔 · $ln",
                lon = t.lon, lat = t.lat,
                kind = "tower", refId = t.id, zoom = 17.0, priority = 10,
                keywords = listOf(t.towerNumber, t.type, t.remark, ln)
            )
        }

        // 六类业务点位
        favorites.value.forEach { f ->
            out += SearchRecord(f.name, "收藏点 · ${f.category}", f.lon, f.lat,
                "favorite", f.id, 17.0, listOf(f.name, f.category, f.note), 15)
        }
        takeoffs.value.forEach { t ->
            out += SearchRecord(t.name, "起飞点 · 海拔 ${t.altitude ?: "—"}m", t.lon, t.lat,
                "takeoff", t.id, 17.0, listOf(t.name, t.note), 15)
        }
        cameras.value.forEach { c ->
            out += SearchRecord(c.name, "视频监控 · ${c.status}", c.lon, c.lat,
                "camera", c.id, 17.0, listOf(c.name, c.status, c.remark, c.rtspUrl), 15)
        }
        guardians.value.forEach { g ->
            out += SearchRecord(g.name, "护线员 · ${g.responsibilitySection ?: "未设置责任段"}",
                g.lastLon, g.lastLat,
                if (g.lastLon != null && g.lastLat != null) "guardian" else "guardian-offline",
                g.id, 16.0, listOf(g.name, g.phone, g.responsibilitySection), 15)
        }
        // 危险点：按「地物类型 + 净空距离」呈现，并纳入报告全部字段供检索
        val dangerLayerName = dangerLayers.value.associate { it.id to it.name }
        dangers.value.forEach { d ->
            val clear = d.clearanceM
            val clearTxt = if (clear == null) null else String.format(java.util.Locale.US, "净空 %.2fm", clear)
            out += SearchRecord(
                title = if (clear != null) {
                    "${d.groundType ?: d.type} ${String.format(java.util.Locale.US, "%.2f", clear)}m"
                } else d.type.ifBlank { "危险点" },
                subtitle = buildString {
                    append("危险点")
                    d.defectLevel?.let { append(" · $it") } ?: append(" · ${d.level} 级")
                    d.towerSpan?.let { append(" · 区间 $it") }
                    d.layerId?.let { id -> dangerLayerName[id]?.let { append(" · $it") } }
                },
                lon = d.lon, lat = d.lat,
                kind = "danger", refId = d.id, zoom = 17.0, priority = 20,
                keywords = listOf(
                    d.type, d.level, d.measure, d.remark, d.towerNumber,
                    d.groundType, d.vegetationType, d.defectLevel, d.towerSpan,
                    d.seqNo, d.measuredAt, clearTxt
                )
            )
        }
        crossings.value.forEach { c ->
            out += SearchRecord(
                title = c.crossObject?.takeIf { it.isNotBlank() } ?: c.crossType,
                subtitle = "交叉跨越 · ${c.crossType}" + (c.towerNumber?.let { " · 杆塔 $it" } ?: ""),
                lon = c.lon, lat = c.lat,
                kind = "crossing", refId = c.id, zoom = 17.0, priority = 20,
                keywords = listOf(c.crossType, c.crossObject, c.remark, c.towerNumber)
            )
        }

        // 现场照片
        photos.value.forEach { p ->
            out += SearchRecord(
                title = p.keywords.ifBlank { p.filePath.substringAfterLast('/') },
                subtitle = "现场照片" + (p.remark?.let { " · $it" } ?: ""),
                lon = p.lon, lat = p.lat,
                kind = "photo", refId = p.id, zoom = 17.0, priority = 30,
                keywords = listOf(p.keywords, p.remark, p.filePath)
            )
        }

        // 自定义绘制标注
        overlays.value.forEach { o ->
            val p = GlobalSearch.firstCoordinate(o.geometryGeojson)
            out += SearchRecord(o.name, "自定义标注 · ${o.type}", p?.first, p?.second,
                "overlay", o.id, 16.0, listOf(o.name, o.type, o.extra), 25)
        }

        // 专题图层 + 专题要素（KML/KMZ/GPX/SHP/GeoJSON 导入的区域边界、巡视区等）
        val layerById = thematicLayers.value.associateBy { it.id }
        val featureCount = thematicFeatures.value.groupingBy { it.layerId }.eachCount()
        val firstCoordByLayer = HashMap<String, Pair<Double, Double>>()
        thematicFeatures.value.forEach { f ->
            if (f.lon != null && f.lat != null && !firstCoordByLayer.containsKey(f.layerId)) {
                firstCoordByLayer[f.layerId] = f.lon to f.lat
            }
        }
        thematicLayers.value.forEach { ly ->
            val p = firstCoordByLayer[ly.id]
                ?: thematicFeatures.value.firstOrNull { it.layerId == ly.id }
                    ?.let { GlobalSearch.firstCoordinate(it.geometryGeojson) }
            out += SearchRecord(
                title = ly.name,
                subtitle = "专题图层 · ${GlobalSearch.geometryLabel(ly.geometryType)} · ${ly.featureCount} 个要素",
                lon = p?.first, lat = p?.second,
                kind = "thematic-layer", refId = ly.id, zoom = 13.0, priority = 8,
                keywords = listOf(ly.name, ly.remark, ly.fileName, ly.sourceFormat)
            )
        }
        thematicFeatures.value.forEach { f ->
            val ly = layerById[f.layerId]
            val composed = ThematicLabels.compose(
                name = f.name,
                propertiesJson = f.propertiesJson,
                layerName = ly?.name,
                layerRemark = ly?.remark,
                kind = f.kind,
                featureCount = featureCount[f.layerId] ?: 1
            )
            val title = composed.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { f.name?.trim().orEmpty() }
                .ifBlank { ly?.name ?: "未命名要素" }
            val propText = ThematicLabels.parseProps(f.propertiesJson)
                .values.joinToString(" ") { it.take(120) }
            val p = if (f.lon != null && f.lat != null) {
                f.lon to f.lat
            } else {
                GlobalSearch.firstCoordinate(f.geometryGeojson)
            }
            out += SearchRecord(
                title = title,
                subtitle = "专题要素 · ${ly?.name ?: "自定义图层"} · ${GlobalSearch.geometryLabel(f.kind)}",
                lon = p?.first, lat = p?.second,
                kind = "thematic", refId = f.id,
                zoom = if (f.kind == "point") 16.0 else 13.0, priority = 12,
                keywords = listOf(f.name, propText, ly?.name, ly?.remark, f.kind)
            )
        }

        // 导入批次（非地图要素，排在最后，仅提供文件名检索）
        batches.value.forEach { b ->
            out += SearchRecord(
                title = b.fileName?.takeIf { it.isNotBlank() } ?: "导入批次",
                subtitle = "导入批次 · ${b.sourceType} · ${b.towerCount} 基杆塔",
                kind = "batch", refId = b.id, priority = 60,
                keywords = listOf(b.fileName, b.remark, b.sourceType)
            )
        }
        return out
    }

    fun focusHit(hit: SearchHit) {
        _searchTarget.value = hit
        viewModelScope.launch {
            if (hit.kind == "tower" && hit.refId != null) {
                _selectedTower.value = db.towerDao().getById(hit.refId)
            }
            if (hit.lon == 0.0 && hit.lat == 0.0) {
                _messages.emit("「${hit.title}」没有坐标，仅展示信息")
            }
        }
    }

    fun clearSearch() {
        _searchHits.value = emptyList()
        _searchTarget.value = null
    }

    fun selectTower(tower: TowerEntity?) {
        _selectedTower.value = tower
    }

    fun clearSelectedTower() {
        _selectedTower.value = null
    }

    // ------------------------------------------------------------------
    // 长按地图坐标 -> 保存为业务点位（1.6.0）
    // ------------------------------------------------------------------
    /**
     * 把地图上的长按坐标写入指定点位图层。
     * 数据库写入统一走 IO 线程，成功后刷新图层版本，图标即时出现在地图上。
     */
    fun addPointAt(kind: MapPointKind, name: String, extra: String, lon: Double, lat: Double) {
        val finalName = MapPointTypes.normalizeName(kind, name)
        val ext = MapPointTypes.cleanExtra(extra)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                when (kind) {
                    MapPointKind.DANGER -> db.pointDao().upsertDanger(
                        DangerPointEntity(
                            id = LineRepository.newId("D"), type = finalName,
                            level = MapPointTypes.normalizeLevel(ext),
                            lon = lon, lat = lat
                        )
                    )
                    MapPointKind.GUARDIAN -> db.pointDao().upsertGuardian(
                        GuardianEntity(
                            id = LineRepository.newId("G"), name = finalName,
                            phone = ext.takeIf { it.isNotBlank() },
                            lastLon = lon, lastLat = lat,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    MapPointKind.FAVORITE -> db.pointDao().upsertFavorite(
                        FavoriteEntity(
                            id = LineRepository.newId("F"), name = finalName,
                            category = "地图标注", lon = lon, lat = lat,
                            note = ext.takeIf { it.isNotBlank() }
                        )
                    )
                    MapPointKind.CAMERA -> db.pointDao().upsertCamera(
                        CameraEntity(
                            id = LineRepository.newId("V"), name = finalName,
                            rtspUrl = ext, lon = lon, lat = lat
                        )
                    )
                    MapPointKind.TAKEOFF -> db.pointDao().upsertTakeoff(
                        TakeoffPointEntity(
                            id = LineRepository.newId("P"), name = finalName,
                            lon = lon, lat = lat,
                            altitude = MapPointTypes.parseAltitude(ext)
                        )
                    )
                    MapPointKind.CROSSING -> db.pointDao().upsertCrossing(
                        CrossingEntity(
                            id = LineRepository.newId("X"),
                            crossType = ext.ifBlank { "其他" },
                            crossObject = finalName, lon = lon, lat = lat
                        )
                    )
                }
            }.onSuccess {
                _layerVersion.value = System.currentTimeMillis()
                _messages.emit(MapPointTypes.savedMessage(kind, finalName))
            }.onFailure {
                _messages.emit("保存失败：${it.message}")
            }
        }
    }

    // ------------------------------------------------------------------
    // 收藏 / 起飞点快捷添加
    // ------------------------------------------------------------------
    fun addFavorite(name: String, category: String, lon: Double, lat: Double, note: String?) {
        viewModelScope.launch {
            pointRepo.upsertFavorite(
                FavoriteEntity(
                    id = LineRepository.newId("F"), name = name, category = category,
                    lon = lon, lat = lat, note = note
                )
            )
            _messages.emit("已添加到收藏点")
        }
    }

    fun addTakeoff(name: String, lon: Double, lat: Double, altitude: Double?, note: String?) {
        viewModelScope.launch {
            pointRepo.upsertTakeoff(
                TakeoffPointEntity(id = LineRepository.newId("T"), name = name, lon = lon, lat = lat, altitude = altitude, note = note)
            )
            _messages.emit("已添加起飞点")
        }
    }

    /** 按当前定位添加收藏点 */
    fun addFavoriteHere(name: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val loc = myLocation.value
            if (loc == null) { onDone(false); return@launch }
            pointRepo.upsertFavorite(
                FavoriteEntity(id = LineRepository.newId("F"), name = name, category = "自定义", lon = loc.lon, lat = loc.lat)
            )
            _layerVersion.value = System.currentTimeMillis()
            onDone(true)
        }
    }

    /** 按当前定位添加起飞点 */
    fun addTakeoffHere(name: String, altitude: Double?, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val loc = myLocation.value
            if (loc == null) { onDone(false); return@launch }
            pointRepo.upsertTakeoff(
                TakeoffPointEntity(
                    id = LineRepository.newId("P"), name = name, lon = loc.lon, lat = loc.lat,
                    altitude = altitude ?: loc.altitude
                )
            )
            _layerVersion.value = System.currentTimeMillis()
            onDone(true)
        }
    }

    // ---- 电缆 ----
    fun addCable(name: String, voltage: Int, lon: Double, lat: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            db.cableDao().upsert(
                com.kunming.powerline.data.local.entity.CableEntity(
                    id = LineRepository.newId("C"), name = name, voltageLevel = voltage,
                    geometryGeojson = "{\"type\":\"LineString\",\"coordinates\":[[$lon,$lat],[$lon,$lat]]}"
                )
            )
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteCable(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.cableDao().deleteById(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    // ---- 交叉跨越 ----
    fun addCrossing(name: String, type: String, lon: Double, lat: Double, distance: Double?) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().upsertCrossing(
                com.kunming.powerline.data.local.entity.CrossingEntity(
                    id = LineRepository.newId("X"), crossType = type, crossObject = name,
                    lon = lon, lat = lat, distance = distance
                )
            )
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteCrossing(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteCrossing(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    // ------------------------------------------------------------------
    // 危险点（1.6.4：图层化 + CSV 报告导入 + 筛选）
    // ------------------------------------------------------------------
    fun addDanger(type: String, level: String, lon: Double, lat: Double, measure: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().upsertDanger(
                DangerPointEntity(
                    id = LineRepository.newId("D"), type = type, level = level,
                    lon = lon, lat = lat, measure = measure
                )
            )
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteDanger(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteDanger(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 图层显隐：一个 CSV 报告一层，可整层关掉 */
    fun setDangerLayerVisible(layerId: String, visible: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            pointRepo.setDangerLayerVisible(layerId, visible)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteDangerLayer(layerId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            pointRepo.deleteDangerLayer(layerId)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已删除危险点图层及其全部点位")
        }
    }

    fun setDangerFilter(f: DangerFilter) {
        _dangerFilter.value = f
        _layerVersion.value = System.currentTimeMillis()
    }

    fun resetDangerFilter() = setDangerFilter(DangerFilter())

    /** 点击类型 chip：加入 / 移出筛选集合；空集合 = 全部 */
    fun toggleDangerCategory(category: String) {
        val cur = _dangerFilter.value
        val next = if (category in cur.categories) cur.categories - category
        else cur.categories + category
        setDangerFilter(cur.copy(categories = next))
    }

    fun setDangerClearanceRange(min: Double?, max: Double?) {
        setDangerFilter(_dangerFilter.value.copy(minClearance = min, maxClearance = max))
    }

    /**
     * 导入净空危险点报告（CSV / 表格）。
     *
     * 每个文件生成一个危险点图层；同名图层重复导入时覆盖旧点位而不是叠加，
     * 避免同一份周报导两次出现双份点。
     */
    fun importDangerCsv(uris: List<Uri>, onDone: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    dangerImporter.load(uri).fold(
                        onSuccess = { it to null },
                        onFailure = { null to "${uri.lastPathSegment}：${it.message ?: "读取失败"}" }
                    )
                }
            }
            val msg = withContext(Dispatchers.IO) { commitDangerLoaded(loaded) }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(msg)
            onDone(msg)
        }
    }

    /**
     * 列出服务器上可导入的危险点 CSV（1.6.8）。
     * 服务端把 CSV 标为 kind=danger-csv；放在 files/危险点/ 下的会带 dangerDir=true，
     * 排序时目录内的报告优先。老服务端没有 dangerDir 字段也能正常显示。
     */
    fun listServerDangerCsv(onDone: (Boolean, String, List<ServerFileDto>) -> Unit) {
        viewModelScope.launch {
            serverFiles.list().fold(
                onSuccess = { all ->
                    val csv = all.filter(ServerFileKind::isDangerCsv)
                        .sortedWith(compareBy(ServerFileKind::dangerSortKey))
                    onDone(true, "共 ${csv.size} 个危险点 CSV", csv)
                },
                onFailure = { e -> onDone(false, "读取失败：${e.message}", emptyList()) }
            )
        }
    }

    /**
     * 从服务器下载选中的危险点 CSV 并导入为图层（1.6.8）。
     * 每个文件 = 一个图层，复用与本地导入完全相同的解析 / 入库逻辑。
     */
    fun importServerDangerCsv(
        files: List<ServerFileDto>,
        onDone: (String) -> Unit
    ) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                files.map { f ->
                    serverFiles.downloadBytes(f).fold(
                        onSuccess = { (name, bytes) ->
                            dangerImporter.loadBytes(name, bytes).fold(
                                onSuccess = { it to null },
                                onFailure = { null to "$name：${it.message ?: "解析失败"}" }
                            )
                        },
                        onFailure = { null to "${f.name}：下载失败 ${it.message ?: ""}" }
                    )
                }
            }
            val msg = withContext(Dispatchers.IO) { commitDangerLoaded(loaded) }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(msg)
            onDone(msg)
        }
    }

    /**
     * 危险点 CSV 公共入库：本地 / 服务器两条路径共用的「解析结果 → 图层」逻辑。
     * @param loaded 每项为 (解析结果, 失败原因) 二选一
     */
    private suspend fun commitDangerLoaded(
        loaded: List<Pair<DangerImporter.Loaded?, String?>>
    ): String {
        var files = 0
        var points = 0
        var failedRows = 0
        val failures = mutableListOf<String>()
        val existingLayers = pointRepo.dangerLayersOnce().associateBy { it.name }
        val allLines = lines.value

        loaded.forEach { (item, err) ->
            if (item == null) {
                err?.let { failures += it }
                return@forEach
            }
            val records = item.result.records
            if (records.isEmpty()) {
                failures += "${item.fileName}：未识别到有效行"
                return@forEach
            }
            val layerId = existingLayers[item.layerName]?.id ?: LineRepository.newId("DL")
            val guess = dangerImporter.guessLineName(item.fileName)
            val line = allLines.firstOrNull { it.name == guess }
                ?: allLines.firstOrNull { item.fileName.contains(it.name) }
            val n = pointRepo.saveDangerLayer(
                layerId = layerId,
                layer = DangerLayerEntity(
                    id = layerId,
                    name = item.layerName,
                    fileName = item.fileName,
                    lineName = line?.name ?: guess
                ),
                records = records,
                lineId = line?.id,
                remark = buildString {
                    append("${records.size} 条")
                    if (guess != null) append(" · $guess")
                    if (item.result.encoding != "UTF-8") append(" · ${item.result.encoding}")
                }
            )
            files++
            points += n
            failedRows += item.result.errors.size
        }

        return buildString {
            if (files > 0) {
                append("已导入 $files 个报告，共 $points 个危险点")
                if (failedRows > 0) append("；跳过 $failedRows 行无效数据")
            } else {
                append("未能导入任何危险点")
            }
            if (failures.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append(failures.take(3).joinToString("\n"))
            }
        }
    }

    // ---- 点要素通用删除 ----
    fun deleteGuardian(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteGuardian(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteCamera(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteCamera(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun addGuardian(name: String, phone: String?, section: String?, lon: Double?, lat: Double?) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().upsertGuardian(
                com.kunming.powerline.data.local.entity.GuardianEntity(
                    id = LineRepository.newId("G"), name = name, phone = phone,
                    responsibilitySection = section, lastLon = lon, lastLat = lat
                )
            )
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun addCamera(name: String, rtspUrl: String, lon: Double, lat: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().upsertCamera(
                com.kunming.powerline.data.local.entity.CameraEntity(
                    id = LineRepository.newId("V"), name = name, rtspUrl = rtspUrl, lon = lon, lat = lat
                )
            )
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    // ---- 收藏 / 起飞点 / 照片 / 标注删除 ----
    fun deleteFavorite(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteFavorite(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteTakeoff(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.pointDao().deleteTakeoff(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    // ------------------------------------------------------------------
    // 各图层的编辑（保存）与文件导入
    // ------------------------------------------------------------------
    fun saveFavorite(f: FavoriteEntity) = edit { db.pointDao().upsertFavorite(f); "收藏点「${f.name}」已保存" }
    fun saveTakeoff(t: TakeoffPointEntity) = edit { db.pointDao().upsertTakeoff(t); "起飞点「${t.name}」已保存" }
    fun saveDanger(d: DangerPointEntity) = edit { db.pointDao().upsertDanger(d); "危险点「${d.type}」已保存" }
    fun saveCrossing(c: CrossingEntity) = edit { db.pointDao().upsertCrossing(c); "交叉跨越「${c.crossObject}」已保存" }
    fun saveCamera(c: CameraEntity) = edit { db.pointDao().upsertCamera(c); "视频监控「${c.name}」已保存" }
    fun saveGuardian(g: GuardianEntity) = edit { db.pointDao().upsertGuardian(g); "护线员「${g.name}」已保存" }
    fun saveCable(c: CableEntity) = edit { db.cableDao().upsert(c); "电缆「${c.name}」已保存" }
    fun saveLine(l: LineEntity) = edit { db.lineDao().upsert(l); "线路「${l.name}」已保存" }

    private fun edit(block: suspend () -> String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block() }
                .onSuccess {
                    _layerVersion.value = System.currentTimeMillis()
                    _messages.emit(it)
                }
                .onFailure { _messages.emit("保存失败：${it.message}") }
        }
    }

    /**
     * 把解析出来的点要素导入某个点位图层
     * @param target favorite / takeoff / danger / crossing / camera / guardian
     */
    fun importPointsTo(target: String, features: List<com.kunming.powerline.data.parser.ImportFeature>): String {
        return try {
            val n = kotlinx.coroutines.runBlocking { pointRepo.importPoints(target, features) }
            _layerVersion.value = System.currentTimeMillis()
            if (n == 0) "没有可导入的点要素（该图层只接收点数据）" else "已导入 $n 个点要素"
        } catch (t: Throwable) {
            "导入失败：${t.message}"
        }
    }

    /** 线要素 → 电缆图层 */
    fun importLinesToCable(features: List<com.kunming.powerline.data.parser.ImportFeature>, voltage: Int): String {
        return try {
            val lines = features.filter { it.kind == "line" || it.kind == "polygon" }
            if (lines.isEmpty()) return "没有可导入的线要素"
            kotlinx.coroutines.runBlocking {
                lines.forEachIndexed { i, f ->
                    db.cableDao().upsert(
                        CableEntity(
                            id = LineRepository.newId("CB"),
                            name = f.name?.takeIf { it.isNotBlank() } ?: "电缆 ${i + 1}",
                            voltageLevel = voltage,
                            geometryGeojson = f.geometryJson,
                            remark = f.properties["description"]
                        )
                    )
                }
            }
            _layerVersion.value = System.currentTimeMillis()
            "已导入 ${lines.size} 段电缆"
        } catch (t: Throwable) {
            "导入失败：${t.message}"
        }
    }

    fun deletePhoto(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.photoDao().deleteById(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteOverlay(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.overlayDao().deleteById(id)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 写入照片记录 */
    /**
     * 从相册 / 文件批量导入现场照片
     *
     * 复制到应用私有目录（content:// 重启后会失效），并读 EXIF 的 GPS 与拍摄时间，
     * 没有 GPS 的照片仍保留记录，只是不会出现在地图上。
     */
    fun importPhotosFromUris(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var ok = 0
            var noGps = 0
            var fail = 0
            val dir = java.io.File(context.filesDir, "photos").apply { mkdirs() }
            uris.forEachIndexed { i, uri ->
                runCatching {
                    val dst = java.io.File(dir, "imp_${System.currentTimeMillis()}_$i.jpg")
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("无法读取文件")
                    input.use { src -> dst.outputStream().use { out -> src.copyTo(out) } }
                    val exif = android.media.ExifInterface(dst.absolutePath)
                    val ll = FloatArray(2)
                    val hasGps = exif.getLatLong(ll)
                    val taken = exif.getAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?.let { raw ->
                        runCatching {
                            java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.US)
                                .parse(raw)?.time
                        }.getOrNull()
                    } ?: System.currentTimeMillis()
                    db.photoDao().upsert(
                        com.kunming.powerline.data.local.entity.PhotoEntity(
                            id = LineRepository.newId("PH"),
                            filePath = dst.absolutePath,
                            keywords = "导入照片",
                            takenAt = taken,
                            lon = if (hasGps) ll[1].toDouble() else null,
                            lat = if (hasGps) ll[0].toDouble() else null
                        )
                    )
                    ok++
                    if (!hasGps) noGps++
                }.onFailure { fail++ }
            }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(
                buildString {
                    append("已导入 $ok 张照片")
                    if (noGps > 0) append("（$noGps 张无 GPS 信息，不会显示在地图上）")
                    if (fail > 0) append("，$fail 张失败")
                }
            )
        }
    }

    fun addPhotoRecord(file: java.io.File, towerId: String?, lon: Double?, lat: Double?, onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val tower = towerId?.let { id -> towers.value.firstOrNull { it.id == id } }
            val lineName = tower?.let { t -> lines.value.firstOrNull { it.id == t.lineId }?.name }
            db.photoDao().upsert(
                com.kunming.powerline.data.local.entity.PhotoEntity(
                    id = LineRepository.newId("PH"),
                    towerId = towerId,
                    filePath = file.absolutePath,
                    keywords = listOfNotNull(lineName, tower?.towerNumber).joinToString(" "),
                    lon = lon, lat = lat
                )
            )
            _layerVersion.value = System.currentTimeMillis()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    // ------------------------------------------------------------------
    // 线路创建 / 删除 / 导入
    // ------------------------------------------------------------------
    fun createEmptyLine(name: String, voltage: Int, start: String?, end: String?, date: String?, remark: String?) {
        viewModelScope.launch {
            val line = LineEntity(
                id = LineRepository.newId("L"), name = name, voltageLevel = voltage,
                startStation = start, endStation = end, inServiceDate = date, remark = remark,
                isEmptyLine = true
            )
            lineRepo.createLine(line)
            _messages.emit("空线路「$name」创建成功，可长按地图添加杆塔")
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun appendTowerToLine(lineId: String, lon: Double, lat: Double) {
        viewModelScope.launch {
            val count = lineRepo.towerOfLine(lineId).size
            val tower = TowerEntity(
                id = LineRepository.newId("TW"), lineId = lineId,
                towerNumber = "${count + 1}", lon = lon, lat = lat, seq = count
            )
            lineRepo.addTower(tower)
            db.lineDao().updateGeometry(lineId, null)
            _messages.emit("已添加杆塔 ${tower.towerNumber}")
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun deleteAllLines() {
        viewModelScope.launch {
            lineRepo.deleteAllLines()
            _messages.emit("已删除全部线路及关联杆塔")
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /**
     * 导入解析结果入库，返回批次
     */
    suspend fun saveImport(result: ParseResult, sourceType: String, fileName: String): ImportBatchEntity =
        withContext(Dispatchers.IO) {
            val batchId = LineRepository.newId("B")
            val lineIds = mutableListOf<String>()
            var towerCount = 0
            result.lines.forEach { il ->
                val lineId = LineRepository.newId("L")
                val towers = il.towers.mapIndexed { i, t ->
                    TowerEntity(
                        id = "${lineId}_t${i}", lineId = lineId, towerNumber = t.towerNumber,
                        lon = t.lon, lat = t.lat, elevation = t.elevation, type = t.type,
                        circuitNo = t.circuitNo, circuitCount = t.circuitCount, seq = i,
                        remark = t.remark
                    )
                }
                val line = LineEntity(
                    id = lineId, name = il.name, voltageLevel = il.voltageLevel,
                    startStation = il.startStation, endStation = il.endStation,
                    inServiceDate = il.inServiceDate, remark = il.remark,
                    isEmptyLine = towers.isEmpty(), importBatchId = batchId
                )
                db.lineDao().upsert(line)
                if (towers.isNotEmpty()) {
                    db.towerDao().upsertAll(towers)
                    lineRepo.rebuildLineGeometry(lineId)
                    towerCount += towers.size
                }
                lineIds.add(lineId)
            }
            val batch = ImportBatchEntity(
                id = batchId, sourceType = sourceType, fileName = fileName,
                status = if (result.errors.isEmpty()) "success" else "partial",
                errorRows = result.errors.size, lineIds = lineIds.joinToString(","),
                towerCount = towerCount
            )
            db.batchDao().upsert(batch)
            _lastBatch.value = batch
            _layerVersion.value = System.currentTimeMillis()
            batch
        }

    fun rollbackBatch(batchId: String) {
        viewModelScope.launch {
            val ok = batchRepo.rollback(batchId)
            _messages.emit(if (ok) "已撤销本次导入" else "超过 5 分钟，无法撤销导入")
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 同步版导入入库（供 Compose 回调直接调用），返回提示文案 */
    fun saveImportSync(result: ParseResult, sourceType: String, fileName: String): String {
        return try {
            val batch = kotlinx.coroutines.runBlocking { saveImport(result, sourceType, fileName) }
            "导入完成：${result.lines.size} 条线路 / ${result.towerCount} 基杆塔" +
                if (result.errors.isEmpty()) "" else "，${result.errors.size} 行被忽略"
        } catch (t: Throwable) {
            "导入失败：${t.message}"
        }
    }

    // ------------------------------------------------------------------
    // 专题图层（点 / 线 / 面）
    // ------------------------------------------------------------------
    fun importThematicSync(result: com.kunming.powerline.data.parser.ThematicParseResult, fileName: String): String {
        return try {
            val (layers, features) = kotlinx.coroutines.runBlocking {
                thematicRepo.save(result, fileName.ifBlank { null })
            }
            _layerVersion.value = System.currentTimeMillis()
            "已导入专题图层：$layers 个图层 / $features 个要素"
        } catch (t: Throwable) {
            "导入失败：${t.message}"
        }
    }

    fun setThematicVisible(id: String, visible: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setVisible(id, visible)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    fun renameThematicLayer(id: String, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.rename(id, name.trim())
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("图层已重命名为「${name.trim()}」")
        }
    }

    /** 改名 + 备注（管理页「编辑」用） */
    fun updateThematicLayer(id: String, name: String, remark: String?) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.rename(id, name.trim())
            thematicRepo.setRemark(id, remark)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已保存「${name.trim()}」")
        }
    }

    /** 单层：是否在地图上显示要素名称 / 备注 */
    fun setThematicLabelVisible(id: String, visible: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setLabelVisible(id, visible)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 单层：面填充透明度 0..0.9 */
    fun setThematicFillOpacity(id: String, opacity: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setFillOpacity(id, opacity)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 单层：线宽 */
    fun setThematicLineWidth(id: String, width: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setLineWidth(id, width)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 批量：全部面图层透明度 */
    fun setAllThematicFillOpacity(opacity: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setAllFillOpacity(opacity)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已把全部区域透明度设为 ${(opacity.coerceIn(0f, 0.9f) * 100).toInt()}%")
        }
    }

    /** 批量：全部图层名称开关 */
    fun setAllThematicLabelVisible(visible: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.setAllLabelVisible(visible)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(if (visible) "已显示全部图层名称" else "已隐藏全部图层名称")
        }
    }

    /** 把专题要素移动到另一个图层 */
    fun moveThematicFeature(featureId: String, targetLayerId: String, targetName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = thematicRepo.moveFeature(featureId, targetLayerId)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(if (ok) "已移动到「$targetName」" else "移动失败：目标图层不存在")
        }
    }

    /**
     * 专题线要素 → 正式线路（单条）
     *
     * 线要素的每个顶点作为一基"虚拟杆塔"，编号 1..N；线路几何由杆塔顺序重建。
     */
    fun convertThematicFeatureToLine(featureId: String, voltage: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val f = thematicRepo.feature(featureId)
            if (f == null || f.kind != "line") {
                _messages.emit("只有线要素可以转为线路")
                return@launch
            }
            val layers = thematicRepo.getLayers()
            val layerName = layers.firstOrNull { it.id == f.layerId }?.name ?: "专题线路"
            val n = createLineFromCoords(
                coords = com.kunming.powerline.ui.map.ThematicLineConverter.lineCoords(f.geometryGeojson),
                name = com.kunming.powerline.ui.map.ThematicLineConverter.lineName(f.name, layerName, 0, 1),
                voltage = voltage
            )
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(
                if (n > 0) "已转为线路（$n 基杆塔）" else "转换失败：线要素坐标不足 2 个点"
            )
        }
    }

    /**
     * 整层批量：该图层所有线要素各转成一条线路
     */
    fun convertThematicLinesToLines(layerId: String, voltage: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val layer = thematicRepo.getLayers().firstOrNull { it.id == layerId }
            if (layer == null) {
                _messages.emit("图层不存在")
                return@launch
            }
            val feats = thematicRepo.featuresOfLayer(layerId).filter { it.kind == "line" }
            if (feats.isEmpty()) {
                _messages.emit("该图层没有线要素，无法转换")
                return@launch
            }
            var lineCount = 0
            var towerCount = 0
            feats.forEachIndexed { i, f ->
                val coords = com.kunming.powerline.ui.map.ThematicLineConverter.lineCoords(f.geometryGeojson)
                val name = com.kunming.powerline.ui.map.ThematicLineConverter.lineName(
                    f.name, layer.name, i, feats.size
                )
                val n = createLineFromCoords(coords, name, voltage)
                if (n > 0) {
                    lineCount++
                    towerCount += n
                }
            }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit(
                if (lineCount > 0) "已转换 $lineCount 条线路 / $towerCount 基杆塔"
                else "转换失败：没有可用的线要素坐标"
            )
        }
    }

    /**
     * 用一组坐标建线路：顶点 → 杆塔（编号 1..N），返回杆塔数（0 表示失败）
     */
    private suspend fun createLineFromCoords(
        coords: List<Pair<Double, Double>>,
        name: String,
        voltage: Int
    ): Int {
        val pts = com.kunming.powerline.ui.map.ThematicLineConverter.dropClosingPoint(coords)
        if (pts.size < com.kunming.powerline.ui.map.ThematicLineConverter.MIN_POINTS) return 0
        val uniqueName = uniqueLineName(name)
        val lineId = com.kunming.powerline.data.repository.LineRepository.newId("LN")
        val line = com.kunming.powerline.data.local.entity.LineEntity(
            id = lineId,
            name = uniqueName,
            voltageLevel = voltage,
            remark = "由专题图层转换"
        )
        lineRepo.createLine(line)
        val nums = com.kunming.powerline.ui.map.ThematicLineConverter.towerNumbers(pts.size)
        val towers = pts.mapIndexed { i, p ->
            com.kunming.powerline.data.local.entity.TowerEntity(
                id = com.kunming.powerline.data.repository.LineRepository.newId("TW"),
                lineId = lineId,
                towerNumber = nums[i],
                lon = p.first,
                lat = p.second,
                seq = i
            )
        }
        lineRepo.addTowers(towers)
        return towers.size
    }

    /** 线路重名自动加序号 */
    private suspend fun uniqueLineName(name: String): String {
        val existing = lineRepo.lineList().map { it.name }.toSet()
        if (name !in existing) return name
        var i = 2
        while ("$name ($i)" in existing) i++
        return "$name ($i)"
    }

    fun deleteThematicLayer(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.delete(id)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已删除专题图层")
        }
    }

    /** 1.4.0 批量删除勾选的专题图层（连带各自要素） */
    fun deleteThematicLayers(ids: Collection<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            ids.forEach { thematicRepo.delete(it) }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已删除 ${ids.size} 个专题图层及要素")
        }
    }

    fun deleteAllThematic() {
        viewModelScope.launch(Dispatchers.IO) {
            thematicRepo.deleteAll()
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已清空全部专题图层")
        }
    }

    /** 同塔多回视觉偏移批量重置 */
    fun resetVisualOffsets() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = db.towerDao().getAll()
            all.filter { it.visualOffsetLon != 0.0 || it.visualOffsetLat != 0.0 }
                .forEach { db.towerDao().updateVisualOffset(it.id, 0.0, 0.0) }
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已重置 ${all.count { it.visualOffsetLon != 0.0 || it.visualOffsetLat != 0.0 }} 基杆塔的显示偏移")
        }
    }

    /** 保存单基杆塔（编辑经纬度/类型等） */
    fun updateTower(tower: TowerEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.towerDao().update(tower)
            lineRepo.rebuildLineGeometry(tower.lineId)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 更新线路基本信息（名称/电压/起止站/投运日期/备注） */
    fun updateLine(line: LineEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.lineDao().upsert(line)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("线路「${line.name}」已保存")
        }
    }

    /** 删除单基杆塔（并重建线路几何） */
    fun deleteTower(tower: TowerEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.towerDao().deleteById(tower.id)
            lineRepo.rebuildLineGeometry(tower.lineId)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 重新按杆塔 seq 排序整条线路的杆塔（编辑后统一调用） */
    fun resequenceTowers(lineId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = db.towerDao().getByLine(lineId)
            list.forEachIndexed { i, t ->
                if (t.seq != i + 1) db.towerDao().update(t.copy(seq = i + 1))
            }
            lineRepo.rebuildLineGeometry(lineId)
            _layerVersion.value = System.currentTimeMillis()
        }
    }

    /** 手动追加杆塔到指定线路 */
    fun addTower(lineId: String, towerNumber: String, lon: Double, lat: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            val seq = (db.towerDao().countByLine(lineId)) + 1
            db.towerDao().upsert(
                TowerEntity(
                    id = LineRepository.newId("T"), lineId = lineId, towerNumber = towerNumber,
                    lon = lon, lat = lat, seq = seq
                )
            )
            lineRepo.rebuildLineGeometry(lineId)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已添加杆塔 $towerNumber")
        }
    }

    // ------------------------------------------------------------------
    // 台账校验 / 杆塔长度
    // ------------------------------------------------------------------
    suspend fun validateLedger(): List<ValidationIssue> = withContext(Dispatchers.IO) { lineRepo.validate() }

    suspend fun calcSection(line: String, from: String?, to: String?) =
        withContext(Dispatchers.IO) { lineRepo.calcTowerSectionLength(line, from, to) }

    fun addOverlay(o: com.kunming.powerline.data.local.entity.CustomOverlayEntity) {
        viewModelScope.launch {
            overlayRepo.upsert(o)
            _layerVersion.value = System.currentTimeMillis()
            _messages.emit("已保存${o.type}标注：${o.name}")
        }
    }

    // ------------------------------------------------------------------
    // 1.2.0 · 自定义地图源（可指向任意自建地图服务器）
    // ------------------------------------------------------------------
    fun newCustomMapId(): String = customMapRepo.newId()

    fun saveCustomMapSource(e: OnlineMapEntity, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val err = com.kunming.powerline.ui.map.CustomMapSource.validate(e.tileUrl)
            if (err != null) {
                onDone("地址不合法：$err")
                return@launch
            }
            customMapRepo.save(e)
            onDone("已保存「${e.name}」，地图已刷新")
        }
    }

    fun deleteCustomMapSource(id: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            customMapRepo.delete(id)
            onDone("已删除该地图源")
        }
    }

    fun toggleCustomMapSource(id: String, enabled: Boolean, onDone: (String) -> Unit) {
        viewModelScope.launch {
            customMapRepo.toggle(id, enabled)
            onDone(if (enabled) "已启用该地图源" else "已停用该地图源")
        }
    }

    /** id 为 null 表示取消自定义主底图，回到内置底图 */
    fun setCustomMapBase(id: String?, onDone: (String) -> Unit) {
        viewModelScope.launch {
            customMapRepo.setBase(id)
            onDone(if (id == null) "已恢复内置底图" else "已设为主底图")
        }
    }

    // ------------------------------------------------------------------
    // 1.2.0 · 自定义图层（用户手动新建空白图层）
    // ------------------------------------------------------------------
    fun createThematicLayer(
        name: String,
        geometryType: String,
        color: Int,
        remark: String?,
        onDone: (Boolean, String) -> Unit
    ) {
        if (name.isBlank()) {
            onDone(false, "图层名称不能为空")
            return
        }
        viewModelScope.launch {
            val layer = thematicRepo.createLayer(name, geometryType, color, remark)
            _layerVersion.value = System.currentTimeMillis()
            onDone(true, "已新建图层「${layer.name}」")
        }
    }

    // ------------------------------------------------------------------
    // 1.2.0 · NAS 数据服务器（下载 / 上传 / 本地 JSON）
    // ------------------------------------------------------------------
    fun listDatasets(onDone: (Boolean, String, List<DatasetMetaDto>) -> Unit) {
        viewModelScope.launch {
            dataSync.listRemote().fold(
                onSuccess = { list -> onDone(true, "共 ${list.size} 个数据集", list) },
                onFailure = { e -> onDone(false, "读取失败：${e.message}", emptyList()) }
            )
        }
    }

    fun uploadDataset(name: String, kind: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在上传数据…"
            val r = dataSync.upload(name, kind)
            _busy.value = null
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "上传失败：${it.message}") }
            )
        }
    }

    fun downloadDataset(id: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在下载数据…"
            val r = dataSync.download(id)
            _busy.value = null
            _layerVersion.value = System.currentTimeMillis()
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "下载失败：${it.message}") }
            )
        }
    }

    fun deleteDataset(id: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            dataSync.deleteRemote(id).fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "删除失败：${it.message}") }
            )
        }
    }

    fun exportDataset(uri: Uri, name: String, kind: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            dataSync.exportToUri(uri, name, kind).fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导出失败：${it.message}") }
            )
        }
    }

    fun importDataset(uri: Uri, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在导入数据…"
            val r = dataSync.importFromUri(uri)
            _busy.value = null
            _layerVersion.value = System.currentTimeMillis()
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导入失败：${it.message}") }
            )
        }
    }

    // ------------------------------------------------------------------
    // 1.3.0 · 服务器原始文件（KML 等） + 全量导出 / 导入
    // ------------------------------------------------------------------
    fun listServerFiles(onDone: (Boolean, String, List<ServerFileDto>) -> Unit) {
        viewModelScope.launch {
            serverFiles.list().fold(
                onSuccess = { list -> onDone(true, "共 ${list.size} 个文件", list) },
                onFailure = { e -> onDone(false, "读取失败：${e.message}", emptyList()) }
            )
        }
    }

    fun uploadServerFile(uri: Uri, fileName: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在上传文件…"
            val r = serverFiles.upload(uri, fileName)
            _busy.value = null
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "上传失败：${it.message}") }
            )
        }
    }

    fun deleteServerFile(id: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            serverFiles.delete(id).fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "删除失败：${it.message}") }
            )
        }
    }

    /** 从服务器下载原始文件，按用户选择导入为线路或专题图层 */
    fun importServerFile(f: ServerFileDto, asThematic: Boolean, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在下载并导入…"
            val r = runCatching {
                val (uri, name) = serverFiles.download(f).getOrThrow()
                importGeoUri(uri, name, asThematic, applyServerNaming = true)
            }
            _busy.value = null
            _layerVersion.value = System.currentTimeMillis()
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导入失败：${it.message}") }
            )
        }
    }

    /**
     * 1.4.0 批量导入：勾选多个服务器文件，逐个下载后一次性导入为线路或专题图层。
     * 单个文件失败不影响其余文件，最后汇总成功数与失败清单。
     */
    fun importServerFiles(files: List<ServerFileDto>, asThematic: Boolean, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            if (files.isEmpty()) {
                onDone(false, "请先勾选要导入的文件")
                return@launch
            }
            var okCount = 0
            val fails = mutableListOf<String>()
            files.forEachIndexed { i, f ->
                _busy.value = "正在批量导入（${i + 1}/${files.size}）…"
                runCatching {
                    val (uri, name) = serverFiles.download(f).getOrThrow()
                    importGeoUri(uri, name, asThematic, applyServerNaming = true)
                }.fold(
                    onSuccess = { okCount++; Unit },
                    onFailure = { fails.add("${f.name}：${it.message ?: "导入失败"}"); Unit }
                )
            }
            _busy.value = null
            _layerVersion.value = System.currentTimeMillis()
            val msg = buildString {
                append("批量导入完成：成功 $okCount / ${files.size}")
                if (fails.isNotEmpty()) {
                    append("，失败 ${fails.size}\n")
                    append(fails.take(3).joinToString("\n"))
                    if (fails.size > 3) append("\n…另有 ${fails.size - 3} 个失败")
                }
            }
            onDone(okCount > 0, msg)
        }
    }

    /** 1.4.0 批量删除服务器文件（服务器上的原始文件，非本机数据） */
    fun deleteServerFiles(ids: List<String>, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            var ok = 0
            ids.forEach { id -> if (serverFiles.delete(id).isSuccess) ok++ }
            _layerVersion.value = System.currentTimeMillis()
            onDone(ok > 0, "已删除服务器文件：$ok / ${ids.size}")
        }
    }

    /** 一键全量导出：所有图层 + 所有线路 + 杆塔（无损备份 JSON） */
    fun exportAllDataset(uri: Uri, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在导出全量数据…"
            val r = dataSync.exportAllToUri(uri)
            _busy.value = null
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导出失败：${it.message}") }
            )
        }
    }

    /** 一键全量导出为通用 GeoJSON（QGIS / Google Earth 可直接打开） */
    fun exportAllGeoJson(uri: Uri, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在导出 GeoJSON…"
            val r = dataSync.exportAllGeoJsonToUri(uri)
            _busy.value = null
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导出失败：${it.message}") }
            )
        }
    }

    /**
     * 「全部导入」：先嗅探是不是 App 私有全量备份 JSON（powerline-dataset/1），
     * 是则无损还原；否则按地理文件解析，asThematic=true 导成专题图层，false 导成线路 + 杆塔。
     */
    fun importAny(uri: Uri, asThematic: Boolean, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _busy.value = "正在导入数据…"
            val r = runCatching {
                if (isAppDataset(uri)) {
                    dataSync.importFromUri(uri).getOrThrow()
                } else {
                    importGeoUri(uri, displayName(uri), asThematic)
                }
            }
            _busy.value = null
            _layerVersion.value = System.currentTimeMillis()
            r.fold(
                onSuccess = { onDone(true, it) },
                onFailure = { onDone(false, "导入失败：${it.message}") }
            )
        }
    }

    /**
     * @param applyServerNaming 服务器文件导入时启用：线路名取文件名、自动识别电压等级。
     *        本地文件导入保持原有行为（沿用文件内部名称）。
     */
    private suspend fun importGeoUri(
        uri: Uri,
        fileName: String,
        asThematic: Boolean,
        applyServerNaming: Boolean = false
    ): String {
        if (asThematic) {
            val result = geoParser.parseThematic(uri, fileName).getOrThrow()
            val (layers, features) = thematicRepo.save(result, fileName.takeIf { it.isNotBlank() })
            return "已导入专题图层：$layers 个图层 / $features 个要素" +
                if (result.errors.isEmpty()) "" else "，${result.errors.size} 处被忽略"
        }
        var result = geoParser.parse(uri, fileName).getOrThrow()
        if (applyServerNaming) result = ServerImportNaming.apply(result, fileName)
        saveImport(result, result.format.ifBlank { "geo" }, fileName)
        return "已导入线路：${result.lines.size} 条 / ${result.towerCount} 基杆塔" +
            if (result.errors.isEmpty()) "" else "，${result.errors.size} 处被忽略"
    }

    /** 读前 4KB 判断是不是 App 导出的全量备份 JSON */
    private suspend fun isAppDataset(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val buf = ByteArray(4096)
            val n = context.contentResolver.openInputStream(uri)?.use { it.read(buf) } ?: -1
            val head = if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
            head.contains("\"schema\"") && head.contains(DatasetBundleDto.SCHEMA)
        }.getOrDefault(false)
    }

    private fun displayName(uri: Uri): String = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: uri.lastPathSegment.orEmpty()
    } catch (t: Throwable) {
        uri.lastPathSegment.orEmpty()
    }

    fun setBusy(msg: String?) {
        _busy.value = msg
    }

    fun postMessage(msg: String) {
        viewModelScope.launch { _messages.emit(msg) }
    }

    fun towerPoints(lineId: String): List<Point> =
        towers.value.filter { it.lineId == lineId }.sortedBy { it.seq }.map { Point.fromLngLat(it.lon, it.lat) }
}


