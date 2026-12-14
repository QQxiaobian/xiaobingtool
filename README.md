# 输电线路工具箱（Android）

输电线路工具箱是一款面向输电线路运维的安卓地图工具。原生安卓（Kotlin + Jetpack Compose + MapLibre Native），
以卫星影像为底图，叠加架空线路、电缆、杆塔、交叉跨越、视频监控、护线员、危险点等业务图层，
并支持导入行政区划图等自定义专题图层（KML/KMZ/GeoJSON/SHP），支持搜索定位、绘制标注、导航、
台账校验、线路导入与数据同步。

- **包名**：`com.kunming.powerline`
- **当前版本**：1.6.8（versionCode 36）
- **minSdk**：26（Android 8.0） · **targetSdk / compileSdk**：34（Android 14）
- **构建**：AGP 8.5.2 / Gradle 8.7 / Kotlin 1.9.24 / JDK 17
- **架构**：MVVM + 单 Activity + Compose Navigation + Hilt
- **Excel**：自研零依赖 xlsx 读写器（`XlsxReader` / `XlsxWriter`），不引入 Apache POI

---

## 1. 功能总览

| 模块 | 能力 |
|---|---|
| 底图 | 天地图 WMTS 10 种组合（云南卫星为默认、卫星+路网、矢量、地形、全国卫星、服务端瓦片版）；切换保持相机位置；服务端失败自动回退在线 |
| 图层 | 10 个业务图层独立红/灰开关；电压分色（500kV `#D32F2F` 5dp、220kV `#1976D2` 4dp、110kV `#F57C00` 3dp、35kV `#388E3C` 2dp）；左下角图例 + 实时「N 条线路 / M 条电缆」 |
| 专题图层 | 自定义点/线/面图层，支持 KML / KMZ / GeoJSON / SHP 导入（含行政区划图）；图层面板可改名、改备注、调透明度/线宽、控制名称显示、批量操作；要素可定位、查看详情、转线路、改所属图层 |
| 区域标注 | 面要素名称以质心独立点标注渲染（规避 MapLibre 面要素排版失效）；要素少时强制全显、要素多时自动碰撞避让；名称按缩放分级出现，可设置起始层级；点击区域弹出信息卡显示 KML 备注与扩展属性 |
| 搜索（1.6.3 全局） | 默认检索**所有图层**的数据：线路、杆塔、电缆、收藏点 / 起飞点 / 危险点 / 交叉跨越 / 视频监控 / 护线员、现场照片、自定义标注、专题图层与专题要素（KML/KMZ/GeoJSON/GPX/SHP 导入的区域边界等）、导入批次；支持空格多关键词 AND、大小写不敏感、名称 / 备注 / 属性匹配，结果标注所属图层与类型，最多 200 条。保留 8 种快捷语法：精确杆塔（线路名+杆塔号）、经纬度（自动识别度分秒）、`照片` / `起飞点` / `视频` / `护线员` / `杆塔` 前缀 |
| 应用图标（1.6.3） | 按「猫头塔」简笔画矢量重绘：猫耳 + 圆脸 + 暖金眼嘴 + 胡须 + 输电塔格构塔身，深蓝底；全套 adaptive icon（含 monochrome 主题图标）、5 档密度 PNG、圆形图标与 512 商店图；「关于应用」页同步展示品牌图 |
| 工具栏 | 地图截图存 `Pictures/输电巡检`、单次定位、放大/缩小、指北针（跟随旋转，点击回正北）；线路自动播放已取消 |
| 坐标操作 | 长按地图空白处弹出坐标操作菜单（单击不做任何响应），可把该坐标设为危险点 / 护线员 / 收藏点 / 视频监控 / 起飞点 / 交叉跨越，也可高德/百度导航到此位置、重置正北；不再提供「当前位置→目标 连线测距」 |
| 绘制 | 线/多边形/圆/矩形/文字；实时球面长度与面积；撤销/删除/暂停/保存；存 Room `custom_overlay`；导出 GeoJSON |
| 设置 | **服务器地址运行时可改**（NAS 主地址一键测试并自动填充，无需重新打包）、标注字号 8–20sp、名称与杆塔点显示级别 6–17、真北/磁北、地图组、地图数据设置、台账校验、内置使用帮助、关于应用 / 检查更新 |
| 显隐联动（1.6.0） | 电压等级筛选同时作用于线路、电缆与杆塔点（关闭的等级不再残留杆塔图标）；低于「名称与杆塔点显示级别」时只画线路、不画杆塔点 |
| 线路管理 | 模板下载、创建空线路、同塔多回显示优化、Excel 导入（列映射/预览/错误导出）、PMS 内网 UPSERT 增量导入、KML/KMZ/GeoJSON/GPX/SHP 导入、全量删除（输入「删除」二次确认）、统一校验规则、导入批次 5 分钟内撤销 |
| 图层导入 | 收藏点/起飞点/危险点/交叉跨越/视频监控/护线员/电缆 7 个图层全部支持 KML/KMZ/GeoJSON/SHP 导入与逐条编辑；影像图层支持从相册批量导入并按 EXIF GPS 定位 |
| 文件解析 | 自写 KML/KMZ/GPX/GeoJSON 解析器；SHP（含 DBF 属性表、GBK 解码、Gauss-Krüger/WebMercator 反算）；KMZ/SHP 支持 zip 打包上传；解析 KML `ExtendedData`/`SimpleData` 扩展属性作为区域名称与备注 |
| 原生能力 | 本机真实 GPS 定位（前台，不上传不共享）、离线瓦片包（mbtiles / 区域预下载）、相机拍照写 Exif GPS、方位角传感器真北、内置使用帮助与在线检查更新 |
| 自定义地图源（1.2.0） | 可添加任意 XYZ / TMS 瓦片服务（含自建 NAS 地图服务器），支持 `{s}` 多子域、256/512 瓦片、TMS 方案、缩放范围与不透明度；启用即叠加显示，其中一个可设为「主底图」替代内置底图，也可一键恢复内置 |
| 自定义图层（1.2.0） | 可手动新建空白图层（名称 / 几何类型 / 颜色 / 备注）；左侧图层面板列出全部自定义图层并**逐个控制是否显示**；图层可导入要素、改归属、转线路，或用服务器数据填充 |
| 数据同步（1.2.0） | NAS / 服务器 / 本地 JSON 三路：上传本机图层、线路与**全部点位**（1.6.4）、浏览并下载服务器数据集、删除远端数据集；导出 / 导入同一份 `powerline-dataset/1` JSON 便于离线流转；按图层 id、线路名、杆塔号、点位 id UPSERT 合并 |
| 服务器原始文件（1.3.0） | 直接把 KML / KMZ / GeoJSON / GPX / SHP(zip) 放进 NAS 的 `files` 目录，App 自动列出、下载并导入为「线路」或「专题图层」；也可从手机上传 / 删除服务器文件；1.6.2 起支持文件夹视图（服务端递归扫描子文件夹）与跨全库按文件名 / 路径搜索 |
| 全量导出导入（1.3.0） | 一键导出本机**全部**图层 + 线路 + 杆塔 + 点位（1.6.4 起含收藏夹与危险点报告），无需填名称 / 选类型；「备份 JSON」可无损还原，「GeoJSON」供 QGIS / Google Earth 等外部系统交换；导入自动识别备份包或按线路 / 图层解析 |
| 批量与命名（1.4.0） | 线路 / 专题图层可勾选批量删除（二次确认）；服务器文件可勾选多个一键导入为线路或图层、批量删除；服务器导入线路时线路名默认取文件名，并自动从文件名识别电压等级（`220kV` / `500千伏` / `110_某某线`）；打包默认服务器地址改为 `192.168.1.12:8902` 单端口（REST / WS / 瓦片同一端口） |
| 状态栏避让（1.4.1） | 所有全屏页面顶部按钮（返回、刷新、批量选择、图层面板关闭、照片查看器关闭）统一下移到状态栏下方，避免被系统状态栏遮挡无法点击；服务器文件页顶部「批量选择」改为醒目按钮，内容区另设一个多选入口，多选时整行均可勾选 |
| 电压图例条数（1.5.0） | 左下角电压等级图例按 500/220/110/35kV 显示各自的线路条数（纯 Kotlin 统计，可单测） |
| 内置帮助（1.5.0） | 帮助主文档改为 App 内置离线页（快速开始 / 导入 / 服务器文件 / 图层 / 地图操作 / 备份 / 关于 / 排障），替代跳转外部网址；搜索语法说明可在帮助页内弹出 |
| 关于应用 · 检查更新（1.5.0） | 设置新增「关于应用」页：显示版本 / 包名 / 构建信息 / 当前服务器地址，一键查询 GitHub 最新 Release 并比对版本（纯 Kotlin 版本号比较可单测），可跳转下载页；网络失败给出兜底入口 |
| 线路单条显隐（1.6.4） | 线路列表每行右侧眼睛图标切换该线路显示 / 隐藏，其杆塔与线路名一并消失；顶部「显示全部 / 隐藏全部」一键恢复；状态持久化到 DataStore，重开 App 仍生效 |
| 危险点报告导入（1.6.4） | 「图层 → 危险点」支持一次多选导入「净空危险点报告」CSV / 表格：**一个文件 = 一个图层**，可整层显隐与删除；自动识别 GB2312 / UTF-8 编码、`102.867557°E` 经纬度写法与带单位表头，逐行跳过并提示无效数据 |
| 危险点筛选与展示（1.6.4） | 列表与地图默认显示「地物类型 + 净空距离」，按缺陷等级着色（重大红 / 紧急橙 / 一般黄）；筛选支持净空距离数字区间（含快捷 ≤7m / ≤10m）与植被 / 地物类型多选；点击查看杆塔区间、水平 / 垂直距离、安全距离等报告原始字段；危险点标注单独成层，10 级即显示 |
| 全量同步扩展（1.6.4） | 数据集新增 `points` 段：收藏夹、起飞点、视频监控、护线员、危险点（含报告图层与净空字段）、交叉跨越、电缆、自定义标注全部纳入上传 / 下载 / 本地 JSON / GeoJSON 导出，此前只同步专题图层与线路台账 |
| 危险点服务器获取（1.6.8） | 「图层 → 危险点 → ☁ 从服务器获取」列出 NAS `files` 目录里的危险点 CSV（`files/危险点/` 目录优先），手动多选后下载并导入为图层；服务端文件白名单加入 `.csv`、CSV 标记 `kind=danger-csv`。图层覆盖复核：数据集已同步除影像图层外的全部 10 类图层，影像按决定走本地管理 |
| 移除位置共享（1.5.0） | 按需求彻底删除位置共享：房间号 / 前台服务 / WebSocket / 保活看护 / 开机自启 / 后台与通知权限 / WS 地址配置全部移除；定位仍使用本机真实 GPS，不上传、不共享；NAS 服务端 `/ws/location` 与 flask-sock 依赖同步删除 |

---

## 1.1 构建验证结果

| 项目 | 结果 |
|---|---|
| `:app:assembleDebug` | ✅ 通过 |
| `:app:assembleRelease`（R8 混淆 + 签名） | ✅ 通过，通用包 46 MB / arm64-v8a 单包 26 MB |
| `:app:testDebugUnitTest` | ✅ 159 项全部通过 |
| 签名校验 `apksigner verify` | ✅ 通过（v1 + v2 + v3 三签齐全；默认显示 `v1: false` 仅因 minSdk 26 只走 v2 验证路径，`--min-sdk-version 23` 可见 v1=true，详见 4.2.1） |
| ABI 覆盖 | arm64-v8a / armeabi-v7a / x86 / x86_64（含夜神、雷电模拟器） |
| 最低系统 | Android 8.0（API 26） |

单元测试覆盖：

- `GeoUtilsTest`：Haversine 距离、折线长、球面面积、点到折线距离、WGS84↔GCJ02 往返（误差 < 1 m）、度分秒解析、中国范围判定
- `ImportValidatorTest`：线路名/电压/坐标/杆塔号重复/空线路等 8 类校验规则
- `TemplateTest` + `XlsxRoundTripTest`：模板包结构、表头一致性、xlsx 写入后读回精度不丢失、空行行号对齐
- `KmlParseTest` / `ThematicParseTest`：KML `Placemark`、`MultiGeometry`、`ExtendedData`/`SimpleData` 扩展属性、名称兜底优先级
- `ShpThematicParseTest`：大端文件头、记录长度、DBF 32 字节字段描述区、点/线/面/MultiPoint 与 Z/M 坐标
- `ThematicLabelTest` / `ThematicAreaLabelTest` / `ThematicNameTest`：标注文案组装、质心点要素生成、备注仅在单要素图层补位、无名图层兜底
- `HeadingIconTest`：指北针图标按方位角旋转的角度映射
- `ServerAddressTest`（1.1.1 / 1.5.0 更新）：主地址归一化、台账 + 瓦片两地址推导、https 与反代路径前缀
- `CustomMapSourceTest`（1.2.0）：XYZ 模板校验、`{s}` 子域展开、TMS 方案、JSON 转义、自定义主底图与叠加层的 style 生成
- `DatasetModelTest`（1.2.0）：数据集统计 / 类型推断 / 名称校验 / 元数据 / Moshi 序列化往返
- `GeoJsonExporterTest`（1.3.0）：全量 GeoJSON 结构 / 要素数量 / 属性 / 转义 / 边界数据
- `ServerFileKindTest`（1.3.0）：服务器文件扩展名分类、二进制标记、本地文件名清洗
- `ServerImportNamingTest`（1.4.0）：服务器文件导入的文件名命名、多条线路加序号、电压等级识别（kV / 千伏 / 数字前缀）、年份不误判、杆塔数据不丢失
- `VoltageStatsTest`（1.5.0）：按 500/220/110/35kV 分别统计线路条数、未知等级忽略、总数守恒
- `VersionCompareTest`（1.5.0）：检查更新的版本号比较（v 前缀、位数不等补零、预发布后缀、旧版本不误判、异常输入不崩溃）
- `MapPointTypesTest` / `TowerVisibilityTest`（1.6.0）：坐标点位类型、电压等级筛选与杆塔点显隐联动
- `ServerFileBrowserTest`（1.6.2）：服务器文件文件夹视图（面包屑、逐级进入返回、跨全库搜索、旧服务端无 `path` 时降级平铺）
- `DangerCsvParserTest`（1.6.4）：GB2312 / UTF-8 BOM 编码探测、`102.867557°E` 与度分秒坐标、带单位表头映射、净空升序、缺坐标行跳过并报行号、超范围拒绝、分号分隔、宽松数值（`>30` / `1,234.5`）
- `DangerFilterTest`（1.6.4）：空筛选、上下限边界、无净空值点不显示、类型多选、类型 + 距离组合、类型计数排序、地图标注与缺陷等级配色
- `DatasetPointsTest`（1.6.4）：点位计入统计 / 摘要 / 元数据、Moshi 往返、只有点位时推断为图层类、旧数据集缺 `points` 可解析、未来新增字段不崩溃
- `GeoJsonPointsTest`（1.6.4）：收藏点与危险点导出为 Point、净空字段完整、要素计数含点位
- `GlobalSearchTest`（1.6.3）：所有图层记录可检索、名称 / 备注 / 属性匹配、多关键词 AND、大小写不敏感、名称匹配度与有无坐标排序、去重、200 条上限、GeoJSON 首坐标解析容错

---

## 2. 环境搭建

### 2.1 必备工具

| 工具 | 版本 |
|---|---|
| Android Studio | Hedgehog（2023.1.1）或更高 |
| JDK | 17（AGP 8.5 要求） |
| Android SDK | Platform 34、Build-Tools 34.0.0 |
| Gradle | 通过 Wrapper 自动下载 8.7，无需单独安装 |

### 2.2 导入工程

```bash
# 1. 用 Android Studio 打开工程根目录（含 settings.gradle.kts 的目录）
# 2. 首次打开会自动下载 Gradle 8.7 与依赖（约 800MB，建议配置国内镜像）

# 或使用命令行（Linux/macOS）
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug
```

Gradle 镜像：默认已使用腾讯云 Gradle 发行包（`gradle/wrapper/gradle-wrapper.properties`），
依赖仓库已配置 Google / Maven Central；国内网络可在 `settings.gradle.kts` 中打开阿里云镜像注释。

### 2.3 配置 local.properties

`local.properties` 位于工程根目录（**不要提交到版本库**），首次使用可从模板复制：

```bash
cp local.properties.template local.properties
```

| 键 | 说明 | 示例 |
|---|---|---|
| `sdk.dir` | Android SDK 路径 | `/Users/xxx/Library/Android/sdk` |
| `TIANDITU_KEY` | 天地图密钥（全国底板） | `abcd1234...` |
| `TIANDITU_KEY_YUNNAN` | 云南天地图密钥（可选，留空复用全国 Key） | `efgh5678...` |
| `AMAP_KEY` | 高德开放平台 Key（定位） | `1a2b3c...` |
| `PMS_BASE_URL` | PMS 内网服务地址，**必须以 `/` 结尾** | 默认 `http://192.168.1.12:8902/` |
| `TILE_SERVER_URL` | 自建瓦片服务模板 | 默认 `http://192.168.1.12:8902/tiles/{z}/{x}/{y}.png` |
| `ROADNET_TILE_URL` | 路网注记瓦片地址（可选，默认用云南天地图注记） | `https://t{s}.tianditu.gov.cn/cva_w/wmts?...` |
| `HELP_DOC_URL` | 在线帮助备用地址（可选，App 主帮助已内置） | `https://github.com/QQxiaobian/xiaobingtool#readme` |
| `PROJECT_URL` / `RELEASES_URL` | 项目主页 / 版本发布页（关于页展示） | GitHub 仓库地址 |
| `UPDATE_CHECK_URL` | 「检查更新」请求的 GitHub Releases API | `.../releases/latest` |
| `RELEASE_STORE_FILE` | 签名文件相对路径 | `keystore/powerline-release.jks` |
| `RELEASE_STORE_PASSWORD` | 密钥库口令 | — |
| `RELEASE_KEY_ALIAS` | 密钥别名 | `powerline` |
| `RELEASE_KEY_PASSWORD` | 密钥口令 | — |

> Key 全部通过 `buildConfigField` 注入，**代码中无硬编码**；未配置时 App 仍可启动，
> 底图会显示空白瓦片，定位需在地图页点击定位按钮后等待。

---

## 3. Key 申请流程

### 3.1 天地图（底图瓦片）

1. 打开 <https://console.tianditu.gov.cn/>，注册并完成个人/单位实名认证。
2. 「应用管理 → 创建新应用」，应用类型选 **浏览器端（Web端）** 或 **Android 端**。
3. 创建后获得一串 32 位 `tk` 密钥，填入 `TIANDITU_KEY`。
4. 云南本地服务需在 <https://yunnan.tianditu.gov.cn/> 单独申请，填入 `TIANDITU_KEY_YUNNAN`。
5. 免费额度约 **每日 5 万次**瓦片请求；巡检队按 10 人规模、浏览半径控制，需在服务端做瓦片缓存
   （配置 `TILE_SERVER_URL` 指向自建缓存服务）。

### 3.2 高德定位（AMap Location）

1. 打开 <https://console.amap.com/>，创建应用（应用名称如「输电线路工具箱」）。
2. 「添加 Key」，**服务平台选择 Android 平台**。
3. `PackageName` 填 `com.kunming.powerline`。
4. `SHA1` 取签名证书指纹：

   ```bash
   keytool -list -v -keystore keystore/powerline-release.jks -alias powerline
   # 取「SHA1:」后的 20 位十六进制（不含空格）
   ```

   调试包与发布包 SHA1 不同，建议在控制台 **同一个 Key 下添加两个 SHA1**，
   或为 debug/release 各建一个 Key。
5. 复制 Key 填入 `AMAP_KEY`。

> 定位 SDK 已本地化为 `app/libs/amapsdk-location.aar`（含 arm64-v8a / armeabi-v7a / x86 / x86_64），
> 模拟器（夜神/雷电）与真机均可运行，无需再联网拉取高德仓库。

### 3.3 PMS 内网（可选）

需运维在内网部署台账服务，实现 `GET /api/lines`、`GET /api/towers?lineId=`、`GET /api/units`、
`GET/POST /api/import/pms-ledger`，字段结构见 `data/remote/model/PmsModels.kt`。

### 3.4 NAS 自建地图 / 线路服务器（可选）

仓库内 [`nas-server/`](nas-server/README.md) 提供一套可直接部署到群晖 / 威联通 / 绿联 / 极空间的
Docker Compose 工程，包含瓦片服务（nginx）、PMS 台账 REST 与原始文件库，
接口已按 App 源码实现并通过实测。

- **1.1.1 起改地址无需重新打包**：在 App「设置 → 服务器（自建 NAS）」里填主地址
  （1.4.0 默认 `192.168.1.12:8902`），点「测试连接」会自动读取 NAS `/health` 返回的台账 / 瓦片两个推荐地址，
  保存后立即生效；高级里还可单独覆盖这两个地址，或一键恢复默认值。
- **1.4.0 起打包默认地址为 `192.168.1.12:8902` 单端口**：PMS REST、瓦片与原始文件库
  都走同一端口的内置 `/tiles/` 路由，nginx 8090 变为可选。NAS 侧把 `.env` 的 `PMS_PORT`
  设为 `8902` 即可对齐；现场端口不同时在 App 设置页改一次即可，服务端代码无需改动。
- 批量分发时也可把 `PMS_BASE_URL` / `TILE_SERVER_URL` 写进
  `local.properties` 编译为默认值，用户设置优先、默认值作兜底。
- NAS 端只需固定内网 IP、放行 `PMS_PORT`（默认 8902，可选 8090）、保证 `/health` 可访问，
  容器不需要预先知道自己的 IP——推荐地址按请求方的 host 自动生成。

详见 [nas-server/README.md](nas-server/README.md)。

---

## 4. 打包与签名

### 4.1 调试包

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

### 4.2 发布包（已签名，可直接安装）

```bash
./gradlew :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

Release 使用 `local.properties` 中的签名配置；若未配置则回退 debug 签名（便于调试）。
本工程已内置一套演示密钥 `keystore/powerline-release.jks`（口令 `powerline2024`，别名 `powerline`），
**正式上线请替换为贵单位自有密钥并妥善保管**，否则后续升级会因签名不一致无法覆盖安装。

#### 4.2.1 签名组成与校验

Release 包同时包含 **v1（JAR）+ v2 + v3** 三种签名，且使用同一张证书：

| 位置 | 内容 |
|---|---|
| `META-INF/MANIFEST.MF` / `CERT.SF` / `CERT.RSA` | v1 JAR 签名文件（"签名文件"指的就是这三个） |
| APK Signing Block（ZIP 中央目录之前） | v2 / v3 签名 |

`app/build.gradle.kts` 中 `enableV1Signing` / `enableV2Signing` / `enableV3Signing`
均为 `true`。注意 `apksigner verify` 不带参数时会按 APK 声明的 `minSdk=26` 选择验证路径，
Android 8.0+ 只需 v2 即可完成验证，因此输出里的 `Verified using v1 scheme: false`
表示「v1 未参与本次验证」，**不是签名缺失**。用
`apksigner verify --min-sdk-version 23 --verbose app-release.apk`
可见 `v1 / v2 / v3` 全部为 `true`。

交付包内随附 `PowerLine-1.5.0-CHECKSUMS.txt`（SHA-256 / MD5 / 大小 / 证书指纹 / 安装排障）、
`PowerLine-1.5.0-signing-cert.pem`（签名证书）与 `verify-apk.sh`（一键校验）。

### 4.3 分 ABI 打包（减小体积，可选）

```bash
./gradlew :app:assembleRelease -PabiSplit=true
```

默认打成一个包含 4 个 ABI 的通用包（约 47MB），便于给夜神/雷电与真机统一分发。

---

## 5. 模拟器与真机调试

| 场景 | 说明 |
|---|---|
| 夜神模拟器 | 系统设置 → 关于平板 → 连点版本号开启开发者选项 → 勾选 USB 调试；`adb connect 127.0.0.1:62001` |
| 雷电模拟器 | 设置 → 其他设置 → 开启 ROOT 与 ADB 调试；`adb connect 127.0.0.1:5555` |
| 安装 | `adb install -r app-release.apk` |
| 授权 | 首次启动会依次申请定位、后台定位、通知权限；Android 12+ 需在系统弹窗中选择「始终允许」 |
| 定位 | 模拟器无 GPS，可在模拟器面板设置测试位置为昆明（102.7123, 25.0401） |
| 看日志 | `adb logcat -s PowerLine MapLibre AMapLocation` |

---

## 6. 目录结构

```
app/src/main/java/com/kunming/powerline/
├── MainActivity.kt                 单 Activity 入口 + 权限申请
├── PowerLineApp.kt                 @HiltAndroidApp，MapLibre 初始化
├── data/
│   ├── local/                      Room：18 张表 / 10 个 DAO（v4）
│   │   ├── entity/Entities.kt      业务实体（线路/杆塔/点位/影像；1.2.0 扩展 online_map 自定义地图源）
│   │   ├── entity/ThematicEntities.kt  专题图层、专题要素
│   │   ├── dao/Daos.kt             业务 DAO（含 online_map 增删查改 / 设主底图）
│   │   ├── dao/ThematicDao.kt      专题 DAO（批量透明度/名称开关/移动要素）
│   │   └── AppDatabase.kt          含 MIGRATION_1_2 / 2_3 / 3_4
│   ├── repository/                 LineRepository、PointRepository、BatchRepository、ThematicRepository、
│   │                               CustomMapSourceRepository（自定义地图源）、DataSyncRepository（NAS 数据同步）
│   ├── prefs/                      SettingsStore（DataStore）、ServerConfig、ServerAddresses
│   ├── location/                   高德定位封装（GCJ02→WGS84，仅本机真实 GPS）
│   ├── offline/                    mbtiles 导入、区域瓦片预下载
│   ├── parser/                     Excel / KML / KMZ / GPX / GeoJSON / SHP 解析、模板生成
│   │   ├── ThematicParser.kt       KML/GeoJSON 专题解析（含 ExtendedData/SimpleData）
│   │   ├── ShapefileThematicReader.kt  SHP+DBF 二进制解析与坐标系反算
│   │   └── GeoFileParser.kt        导入入口（含 zip 解包与格式嗅探）
│   ├── remote/                     PmsApi（含 api/datasets）、PmsRepository、
│   │                               PmsModels.kt / DatasetModels.kt（powerline-dataset/1）
│   └── sensor/CompassSensor.kt     方位角 + 磁偏角（真北）
├── di/                             AppModule（Database / DAO / OkHttp / Retrofit）、ServerUrlInterceptor
├── ui/
│   ├── MapScreen.kt                主地图页
│   ├── MapViewModel.kt             全部状态与业务动作（导入/转线路/编辑/同步）
│   ├── map/                        MapController、LayerRenderer、Basemap、CustomMapSource、底图与图标
│   │   ├── ThematicLabels.kt       专题标注文案组装与兜底规则
│   │   ├── ThematicInfoDialog.kt   要素信息卡（KML 备注/扩展属性）
│   │   └── ThematicLineConverter.kt 专题线 → 线路（顶点映射杆塔号）
│   ├── layer/                      图层枚举、图层面板（含自定义图层逐层开关）、电压图例
│   ├── search/                     搜索栏、结果列表（15 种图层类型标签）与搜索语法说明弹窗（帮助页内调用）
│   ├── layermanage/DangerScreens.kt 1.6.4 危险点模块：报告导入 / 图层显隐 / 净空与植被筛选 / 点位列表
│   ├── draw/                       绘制工具栏与状态机
│   ├── importui/                   创建/导入线路全流程
│   ├── layermanage/                各图层管理页
│   │   ├── LayerImportEdit.kt      通用导入条与编辑弹窗（7 个业务图层复用）
│   │   ├── ThematicLayerScreen.kt  专题图层管理（1.2.0 新建空白图层 / 名称/透明度/线宽/批量/转线路；1.4.0 批量勾选删除）
│   │   └── LineEditScreen.kt       线路编辑
│   ├── settings/                   设置面板、服务器地址、地图数据设置、内置帮助与关于页
│   │   ├── CustomMapSourceScreen.kt  1.2.0 自定义地图源管理
│   │   ├── DataSyncScreen.kt         1.2.0 NAS 数据同步；1.3.0 增加全量导出导入
│   │   ├── ServerFilesScreen.kt      1.3.0 服务器原始文件（KML 等）浏览与导入；1.4.0 批量勾选导入；1.4.1 状态栏避让 + 双多选入口
│   │   ├── HelpScreen.kt             1.5.0 内置离线使用帮助
│   │   └── AboutScreen.kt            1.5.0 关于应用 / 检查更新
│   ├── common/                     通用 Compose 组件
│   └── theme/                      配色与排版（主色 #B71C1C）
├── domain/                         领域模型
├── util/                           坐标计算、GeoJSON 构造、文件保存、拍照 Exif；GlobalSearch（全局搜索内核）、DangerFilter / DangerText（1.6.4 危险点筛选与文案）
└── res/                            mipmap-*/ic_launcher*.png、drawable/ic_launcher_{background,foreground}.xml（1.6.3 猫头塔 adaptive icon / monochrome）、ic_brand.png 品牌图

nas-server/                         NAS 自建服务（Docker Compose，默认 8902 单端口，可用 .env 改）
├── pms/app.py                      Flask：台账 REST / 数据集 API / 原始文件库 / XYZ 瓦片
├── tools/dataset_cli.py            1.2.0 数据集命令行管理（list/upload/download/delete）
├── tools/file_cli.py               1.3.0 服务器原始文件命令行管理（list/upload/download/delete）
├── nginx/default.conf              可选 8090 瓦片静态服务
└── README.md                       部署与验收说明
```

---

## 7. 关键实现说明

### 7.1 坐标系

- 内部统一使用 **WGS84**（CGCS2000 可视为等同）。
- 高德 SDK 返回 GCJ02，已用迭代法反算为 WGS84 后再入库与绘制。
- 调用高德/百度导航 Intent 时，再把 WGS84 正向转换为 GCJ02/BD09。

### 7.2 同塔多回显示

同一坐标 5m 内的多基杆塔视为同址，按回路顺号做 3m 递进（上限 25m）的**绘制偏移**，
杆塔号后追加 Ⅰ/Ⅱ/Ⅲ。真实坐标不变，测距与台账仍用原始经纬度。

### 7.3 离线瓦片

- `mbtiles` 导入后解包为 `tiles/<包名>/{z}/{x}/{y}.png`（自动把 TMS 的 y 轴翻转成 XYZ）。
- 区域预下载按矩形范围 + 层级区间拉取天地图瓦片，可断点续传（已存在文件跳过）。
- 存储位置：`/Android/data/com.kunming.powerline/files/tiles/`，卸载即清理，无需存储权限。

### 7.4 定位（仅本机真实 GPS）

定位由高德 SDK 在 App 前台采集，用于「我的位置」、单次定位、罗盘朝向与巡检轨迹，
**全部留在本机，不上传、不共享**。1.5.0 起位置共享功能及其前台服务 / 后台保活 / 开机自启
已整体删除，App 只申请前台定位权限，不再需要后台定位、通知与前台服务权限。

### 7.5 导入校验规则

| 规则 | 处理 |
|---|---|
| 线路名为空 / 电压等级不在 500·220·110·35 | 整行错误，不导入 |
| 杆塔号为空，或同一线路内重复 | 该行错误 |
| 经纬度缺失、为 0,0、越出中国范围（73~136E / 3~54N） | 该行错误 |
| 杆塔间距 > 1500m 或 < 5m | 警告（不阻断） |
| 导入后可撤销 | 5 分钟内按 `import_batch_id` 回滚 |

错误行可导出为 CSV（UTF-8 BOM，Excel 直接打开不乱码）。

### 7.6 专题图层与名称标注

专题图层是独立的点/线/面数据容器（`thematic_layer` + `thematic_feature`），与业务图层互不影响。

**名称渲染策略**（这是本项目踩坑最多的地方）：

- MapLibre Native 在 `Polygon` 几何上排版文字极不稳定，面要素名称常常整层不显示。
  因此面名称**不挂在面图层上**，而是在 `LayerRenderer.polygonLabelFeatures()` 中为每个面计算质心，
  生成一个独立的 `Point` 要素写入 `SRC_AREA_LABEL`，由 `LYR_AREA_LABEL` 单独渲染。
- 图层要素数 ≤ `DENSE_LABEL_THRESHOLD`（120）时走普通名称层，`textAllowOverlap(true)`，
  名称**强制全显不参与碰撞剔除**；超过阈值切换到 `LYR_THEMATIC_LABEL_DENSE`，
  开启碰撞避让，避免满屏重叠。
- 名称分级显示（避免一次性排版几千条文字）：
  - **区域名称**（`LYR_AREA_LABEL` / `DENSE`）固定 **3 级起**，不受用户设置约束，
    打开地图就能在区域内看到名字；面用质心、边界线用几何中点生成独立点要素，
    用户导入的"行政区划边界"（线）也纳入这一层；
    >120 要素自动切碰撞避让层，>400 要素不再逐个标注；
  - **业务点位名称**（`LYR_POINT_LABEL`）固定 **12 级起**，收藏/起飞/交叉/视频/护线/危险
    的图标常显，文字在低缩放一个都不排版（1.1.0 之前每个图标层都自带 textField，是卡顿主因）；
  - 线路名 / 专题点名 / 杆塔号仍跟随用户设置（默认 11 级，6–17 可调），杆塔号再抬 2.5 级；
  - 杆塔图标在 <5 级不绘制，全省视野几千个图标没有意义。
- 名称兜底顺序：**要素名 → 备注首段（≤12 字）→ 图层名 → 图层备注**。
  行政区划数据经常只有 `<description>` 没有 `<name>`，1.0.17 起直接用备注首段当地图标注
  （按逗号/顿号切句，超出截断），保证每个区域都有字可看；备注与名称重复时第二行只留后半句。
  备注只在**单要素图层**时整段补位为第二行，多要素图层不重复挂同一段备注。

**KML 备注**：解析 `Placemark` 下的 `description`，以及 `ExtendedData/Data/value`、
`SchemaData/SimpleData`。行政区划图的名称通常只存在于扩展属性中（`name`、`NAME`、`名称` 等键），
若缺失会导致入库名称为空、地图上无标注——**v1.0.15 之前导入的图层需删除后重新导入**。

### 7.7 专题要素转线路

`convertThematicFeatureToLine()` 把专题线/面边界转为正式线路：

- 至少 2 个顶点（`MIN_POINTS`），闭合环自动去掉重复的首尾点；
- 顶点按顺序映射为 `1..N` 号杆塔，间距与走向保持原始坐标；
- 线路名取要素名，重名时追加 `(2)`、`(3)` 保证唯一；
- 支持单条转换与整层批量转换，批量转换前会提示影响条数。

### 7.8 数据库迁移

`AppDatabase` 当前 `version = 4`，全部迁移都是 `ALTER TABLE ... ADD COLUMN` + 默认值，
升级时旧库直接补默认值，**不需要清库或重导数据**。

| 迁移 | 表 | 新增字段 |
|---|---|---|
| `MIGRATION_1_2` | — | 新建 `thematic_layer` / `thematic_feature` 两张表 |
| `MIGRATION_2_3` | `thematic_layer` | `labelVisible`(INTEGER 1)、`fillOpacity`(REAL 0.22)、`lineWidth`(REAL 2.2) |
| `MIGRATION_3_4` | `online_map` | `tileSize`(256)、`scheme`(可空=xyz)、`opacity`(1.0)、`asBase`(0)、`attribution`、`sortOrder`(0) |

> v1.0.15 之前入库的专题要素若名称为空，仍需重新导入才能显示标注（见 7.6）。

### 7.9 自定义地图源 / 自定义地图服务器

入口：**设置 → 自定义地图与数据 → 自定义地图源**。

- 模板必须含 `{z}/{x}/{y}`，可选 `{s}` 子域占位符（配合 `a,b,c` 展开成多 URL 轮询）；
  支持 `http(s)://` 与 `file://`，可设 256/512 瓦片、TMS 方案、缩放范围、叠加不透明度。
- 模板合法性在保存前用 `CustomMapSource.validate()` 校验，进 style JSON 前统一转义，避免注入破坏样式。
- 启用的源作为半透明叠加层渲染；`asBase=true` 的源（最多一个，由 `setBase()` 互斥保证）
  **替代**内置底图成为主底图。增删 / 启停 / 切换主底图都会重建 style 并保留相机位置。
- 与「服务器地址」设置的区别：服务器地址只替换内置「服务器版」底图的主机与端口；
  自定义地图源是完整自定义的瓦片模板，可指向任意第三方或自建地图服务器。

### 7.10 自定义图层与逐层显示

- **专题图层管理 → 新建**：创建空白自定义图层（名称、点/线/面/混合、颜色、备注），
  之后可导入要素、修改要素所属图层、转线路，或用服务器数据填充。
- 左侧「图层」面板在 11 个固定业务开关之外，额外列出全部自定义图层，
  每个独立开关控制 `thematic_layer.visible`；`LayerRenderer` 按 `visible` 过滤要素，
  关闭某层不影响其它层，也不影响名称 / 透明度等设置。

### 7.11 数据同步（NAS / 服务器 / 本地 JSON）

统一格式 `powerline-dataset/1`（`DatasetBundleDto`）：
`layers[]`（专题图层，含 `features[]`）+ `ledger`（线路 / 杆塔）+ `points`（点位，1.6.4 新增）。
App 端由 `DataSyncRepository` 负责组装、上传、下载合并与本地文件读写，字段映射集中在
`DatasetPointMappers`。

`points` 段覆盖全部点位类数据，此前这些数据**不在**数据集里（只导出了专题图层与线路台账）：

| 键 | 内容 | 关键字段 |
|---|---|---|
| `favorites` | 收藏夹 | 名称、分类、经纬度、备注 |
| `dangerLayers` | 危险点报告图层（一个 CSV 一层） | 名称、文件名、线路名、显隐 |
| `dangers` | 危险点 | 地物类型、净空实测距离、安全距离、缺陷等级、杆塔区间、水平 / 垂直距离、植被类型、测量时间等 |
| `takeoffs` | 无人机起飞点 | 名称、海拔、备注 |
| `cameras` | 视频监控 | 名称、RTSP 地址、在线状态 |
| `guardians` | 护线员 | 姓名、电话、责任段、最近位置 |
| `crossings` | 交叉跨越 | 跨越类型 / 对象、距离、杆塔号 |
| `cables` | 输电电缆 | 电压等级、几何、起止节点、长度 |
| `overlays` | 自定义标注 | 类型、几何、颜色、字号 |

**图层覆盖清单（1.6.8 复核）**：数据集已覆盖 App 11 类图层中的 10 类——架空线路 / 杆塔（`ledger`）、专题图层（`layers`）、电缆 / 收藏 / 起飞点 / 交叉跨越 / 视频监控 / 护线员 / 危险点 / 自定义标注（`points`）。**唯一不纳入的是影像图层（照片本体）**——照片文件较大且按产品决定走本地管理，不进数据集。`DatasetCoverageTest`（3 项）固化此契约，防止回归。

| 动作 | App 入口 | 服务端 |
|---|---|---|
| 上传本机数据 | 数据同步 → 上传到服务器 | `POST /api/datasets` |
| 列出 / 下载 / 删除 | 数据同步 → 服务器上的数据集 | `GET /api/datasets`、`GET /api/datasets/{id}`、`DELETE` |
| 本地导出 / 导入 | 数据同步 → 导出 / 导入本地 JSON | 不联网，与服务端格式完全一致 |

- 下载 / 导入按图层 id、线路名、杆塔号、点位 id UPSERT：同 id 图层先清旧要素再写入，
  重复操作不会产生重复数据；同名图层以服务器版本为准（会覆盖本地显示开关）。
- 危险点按「图层 + 点位」两级同步：图层先落库再写点，`layerId` 会重新映射，
  保证换机后仍按报告分组、筛选字段（净空距离 / 植被类型）可用。
- 服务端 `/api/datasets` 元数据新增 `pointCount`，数据同步页显示「N 点位」；
  payload 原样存储，**老版本服务端不升级也能正常收发**（只是不显示点位数）。
- 上传 / 下载都走运行时 `PMS_BASE_URL`（`ServerUrlInterceptor` 动态改写），
  改 NAS 地址后无需重新打包；开启 `API_TOKEN` 时由 NAS 侧统一鉴权。
- NAS 端部署见 [`nas-server/README.md`](nas-server/README.md) 的「数据集服务」章节，
  也可使用 `nas-server/tools/dataset_cli.py` 在电脑端批量管理。

### 7.12 加载服务器上的 KML 等原始文件

服务端扫描 NAS 的 `files` 目录（默认 `/data/files`，docker compose 里是 `nas-server/data/files/`），
App「设置 → 自定义地图与数据 → 服务器文件」自动列出
`KML / KMZ / GeoJSON / JSON / GPX / SHP(zip)`：

- **最常用**：直接把文件拷进 NAS 共享目录，不必先在 App 里上传；`/health` 的 `files` 字段可确认扫描结果。
- 每个文件可选「导入为线路」（解析成线路 + 杆塔）或「导入为图层」（保留原始点 / 线 / 面），
  与本地文件导入走同一套 `GeoFileParser` / `ThematicParser`。
- 下载后落到 App 私有缓存目录，服务器上的原文件保持不动，可重复导入。
- 也可从手机上传本地文件、删除服务器文件；电脑端用 `nas-server/tools/file_cli.py` 批量管理。

> 中文文件名统一走 `X-File-Name`（UTF-8 URL 编码），避免 multipart header 乱码；
> 服务端按文件名哈希生成 ASCII `id`，中文名不会破坏下载 URL。
> 与 `/api/datasets` 的结构化数据集互不冲突：一个是原始数据文件、一个是打包后的 JSON。

**危险点 CSV 从服务器获取（1.6.8）**：服务端文件白名单加入 `.csv`，CSV 统一标记为
`kind=danger-csv`；把报告放进 `files/危险点/` 目录的还会带 `dangerDir=true`，
App 危险点页「☁ 从服务器获取」会优先列出该目录的报告。用户手动勾选多个 CSV 后下载，
按现有 `DangerCsvParser`（GB2312 / UTF-8 自适应）解析，**每个文件成为一个危险点图层**，
与本地导入走完全相同的入库逻辑（同名覆盖）。这补充了「数据集同步」之外的另一条危险点更新通道——
数据集同步负责点位的结构化备份，服务器 CSV 负责直接投放现场报告文件。
> 注意：需把 NAS 服务端更新到 1.6.8（或手动在 `app.py` 白名单加 `.csv`），否则 `/api/files` 不列出 CSV。

### 7.13 全部线路 / 图层 导出与导入

「设置 → 自定义地图与数据 → 数据同步」顶部新增一键全量入口，**无需填名称、无需选图层/线路类型**：

| 动作 | 格式 | 用途 |
|---|---|---|
| 全量导出 备份 JSON | `powerline-dataset/1` | 无损：图层显示设置、要素属性、线路台账、杆塔编号全部保留，可在另一台手机完整还原 |
| 全量导出 GeoJSON | `FeatureCollection` | 通用交换：线路 `LineString`、杆塔 `Point`、专题要素原始 geometry，QGIS / Google Earth 可直接打开 |
| 全量导入 · 线路 / 图层 | 自动识别 | 先嗅探是不是 App 备份包；是则无损还原，否则按所选「线路」或「图层」解析地理文件 |

导入按图层 id、线路名、杆塔号 UPSERT 合并，重复导入不会产生重复数据。
GeoJSON 是交换格式，语义转换时杆塔编号可能变化；**App 之间迁移请用备份 JSON**。
`GeoJsonExporter` 为纯 Kotlin 实现（不依赖 `org.json`），有 7 项单元测试覆盖结构与转义。

---

## 8. 常见问题

**Q: 提示「安装包没有签名文件 / 应用未安装 / 解析包错误」？**
APK 本身 **v1 + v2 + v3 签名齐全**（见 4.2.1），绝大多数安装失败是**下载文件不完整**：
先核对文件大小与 SHA-256 是否与交付包内对应版本的 `PowerLine-<版本>-CHECKSUMS.txt`
一致；GitHub Release 的大文件在国内网络下容易中断或被截断，建议用支持断点续传的
工具下载后比对哈希。其余按顺序排查：微信 / QQ 传输被追加 `.1` 后缀或转存损坏、
系统低于 Android 8.0、国产 ROM「纯净模式 / 安装拦截」、旧版签名不一致需先卸载。
兜底执行 `adb install -r PowerLine-<版本>.apk` 看 `INSTALL_FAILED_*` 确切错误码，
完整清单见交付包 `CHECKSUMS.txt` 第四节，或运行 `bash verify-apk.sh` 自检。

**Q: 地图白屏 / 只显示网格？**
检查 `TIANDITU_KEY` 是否有效，以及是否在天地图控制台把应用的「服务配额」用尽。抓包可见 `tk` 无效返回 403。

**Q: 定位一直提示失败？**
1) 确认 `AMAP_KEY` 的 PackageName 与 SHA1 匹配当前安装包；2) 模拟器需在面板设置测试位置；3) 首次需在隐私弹窗点「同意」。

**Q: Release 包安装后闪退，Debug 正常？**
R8 已保留 MapLibre / 高德 / Moshi / Room 实体 / POI 相关类（见 `app/proguard-rules.pro`）。
若新增反射调用类，需补充 `-keep` 规则。

**Q: 导入 Excel 提示「未能识别杆塔号/经度/纬度列」？**
表头需与模板一致或使用别名（见 `ExcelParser.TemplateColumns.aliases`），也可在预览页手动指定列。

**Q: 定位偶尔不刷新 / 切后台后不更新？**
1.5.0 起已移除位置共享后台服务，定位仅在 App 前台使用真实 GPS，切到后台系统可能暂停定位属正常现象。
回到前台点右侧「定位」按钮即可刷新到当前位置；若长时间无定位，检查系统已授予前台定位权限。

**Q: 导入了行政区划图，但区域一个名称都不显示？**
按以下顺序排查：

1. 进入「图层 → 专题图层」，确认该图层的**名称开关**为开启，卡片上会显示「名称 n/m」——
   `n` 是能取到名称的要素数，`n = 0` 说明名称根本没解析入库；
2. 1.1.0 起区域名称固定 3 级显示、不受名称阈值设置影响；若仍看不到，
   确认专题图层总开关与图层「名称」开关都是开启状态；
3. **1.0.17 起**名称缺失会自动用备注首段兜底（截 12 字），旧图层不重导也能看到文字；
   若连备注都没有，说明 KML 里既没有 `<name>` 也没有 `<description>`，
   需检查源文件是否只有几何、属性放在外部 DBF / 表格里。

**Q: 面要素名称在 MapLibre 上不显示，是不是数据问题？**
不是。MapLibre Native 对 `Polygon` 的文字排版支持不稳定，本项目已改为在面质心生成独立点要素
（`SRC_AREA_LABEL`）来渲染名称，不依赖面要素自带的 label。

---

## 9. 版本

| 版本 | 日期 | 说明 |
|---|---|---|
| 1.6.8 | 2026-12 | ① **危险点图层可从服务器获取 CSV**：服务端文件白名单加入 `.csv`，CSV 标记为 `kind=danger-csv`，放在 `files/危险点/` 目录的额外标记 `dangerDir=true`；App 危险点页新增「从服务器获取」入口，列出服务器 CSV（危险点目录优先）、手动多选后下载并按现有解析器导入，每个文件成为一个图层（复用本地导入的解析 / 入库逻辑）。② **全图层同步复核**：确认数据集已覆盖除影像图层外的全部 11 类图层（影像按产品决定不纳入），新增 `DatasetCoverageTest` 3 项固化契约；新增 `ServerDangerCsvTest` 6 项。476 项单测（debug+release 各 238）全部通过。服务端 `/health` 版本跟随 1.6.8，已部署服务需更新才能识别 `.csv`（不更新则危险点页看不到服务器 CSV） |
| 1.6.7 | 2026-11 | 修复真北 / 罗盘跟随方向：MapLibre 的 `bearing` 是「屏幕正上方对应的罗盘方位」，车头朝上时应为正的设备方位；此前误用 `-az`，导致手机顺时针转时地图也顺时针转、屏幕上方显示相反方位（朝东却显示西在上），方向箭头还以 2 倍速乱转。新增 `MapBearing` 纯函数统一换算（`bearing = 设备方位`，规范化 + 最短角差），真北模式 / 导航跟随 / 单次定位的 4 处 bearing 全部改正，新增 `MapBearingTest` 8 项（东西南北、越界归一、箭头恒指上方、旧负号反例、最短角差）。232 项单测全部通过。服务端仅 `/health` 版本号跟随，无功能改动 |
| 1.6.6 | 2026-11 | 修复「设置」页返回导航：此前从设置页点进服务器设置 / 数据同步 / 自定义地图源 / 帮助 / 关于等子页面时，会先关闭设置页再打开子页，导致子页面点返回直接回到主界面。现改为子页面覆盖在设置页之上、设置页保留在导航栈底，返回子页面后自然回到设置页；「关于 → 使用帮助」同样保留关于页，可逐级返回；系统返回键的关闭顺序与页面层级一致。224 项单测全部通过。服务端仅 `/health` 版本号跟随，无功能改动 |
| 1.6.5 | 2026-11 | 修复危险点报告文件名 → 线路名的推断：旧规则字符类只收中文与字母数字，现场线路名带罗马数字回路号（如 `220kV昆钢Ⅰ回线`）时会从中间重新匹配，被误判成「回线」，导致导入的图层挂到不存在的线路上。改为「排除空白 / 括号 / 逗号顿号 / 斜杠 / 下划线 + 非贪婪取到第一个『线』」，同时把 `layerNameOf` / `guessLineName` 下沉到 `companion object` 便于单测直接覆盖。新增 `DangerImporterNameTest` 7 项（罗马数字、千伏中文写法、下划线后缀、无线路名兜底等），224 项单测全部通过。服务端仅 `/health` 版本号跟随，无功能改动 |
| 1.6.4 | 2026-11 | ① **全部图层与收藏夹接入同步**：数据集新增 `points` 段（收藏夹 / 起飞点 / 视频监控 / 护线员 / 危险点 / 交叉跨越 / 电缆 / 自定义标注），此前只导出专题图层与线路台账；`GeoJsonExporter` 同步导出点位，服务端元数据新增 `pointCount`。② **线路单条显隐**：线路列表眼睛开关，隐藏后线路、线路名与杆塔一起消失，状态持久化，另提供显示 / 隐藏全部。③ **危险点模块重写**：新增 `danger_layer` 表（一个 CSV = 一个图层）与 14 个报告字段，Room v5 迁移；`DangerCsvParser` 支持 GB2312 / UTF-8 编码探测、`102.867557°E` 经纬度、带单位表头与逐行容错；列表与地图默认显示「地物类型 + 净空距离」，按缺陷等级着色，支持净空距离区间与植被 / 地物类型筛选，危险点标注独立成层（10 级显示）。新增 `DangerCsvParserTest` 14 项、`DangerFilterTest` 12 项、`DatasetPointsTest` 8 项、`GeoJsonPointsTest` 4 项等，217 项单测全部通过 |
| 1.6.3 | 2026-11 | ① 应用图标改用矢量重绘的「猫头塔」形象（adaptive icon / monochrome 主题图标 / 5 档密度 PNG / 圆形图标 / 512 商店图 /「关于应用」页品牌图）；② 搜索升级为**全局搜索**，覆盖所有图层数据：新增 `GlobalSearch` 纯函数内核与 `SearchRecord` 归一化记录，`MapViewModel.doSearch` 把全部数据源拍平后统一检索，补齐危险点 / 交叉跨越 / 自定义标注 / 专题图层 / 专题要素 / 照片 / 导入批次等此前搜不到的类型；电缆与专题要素可从 GeoJSON 几何取首坐标实现定位，无坐标结果不再吞掉点击；`SearchBar` 结果标签补齐 15 种类型、帮助弹窗与内置帮助同步。新增 `GlobalSearchTest` 13 项单测，177 项单测全部通过 |
| 1.6.2 | 2026-11 | 服务器文件库支持文件夹视图与搜索：服务端 `/api/files` 递归扫描子文件夹并返回相对路径 `path`（id 改为相对路径哈希，同名文件不同文件夹互不冲突），上传支持 `X-File-Dir` 指定子目录（自动创建、拒绝 `..`）、删除后自动清理空目录；App 新增 `ServerFileBrowser`（面包屑 / 逐级进入返回 / 跨全库搜索），搜索结果显示文件所在路径；新旧版本 App 与服务端自动兼容降级为平铺视图。修复 Werkzeug 3.x 下 raw body 上传被 `request.files` 消费导致「文件内容为空」的问题。新增 `ServerFileBrowserTest` 5 项单测 |
| 1.6.0 | 2026-11 | 按需求：① 取消「当前位置→目标 连线测距」（删除菜单项、导航连线图层与 ViewModel 状态）；② 长按地图坐标可直接设为危险点 / 护线员 / 收藏点 / 视频监控 / 起飞点 / 交叉跨越（新增 `MapPointTypes` 与坐标操作菜单）；③ 电压等级筛选联动杆塔点、低缩放级别只显示线路（新增 `TowerVisibility`，`applyLabelZoom` 联动 `LYR_TOWER`）；④ 界面、示例数据与文档全面清除单位名称；⑤ 应用名改为「输电线路工具箱」；⑥ 删除线路漫游自动播放。新增 `MapPointTypesTest` / `TowerVisibilityTest`，159 项单测全部通过 |
| 1.6.1 | 2026-11 | 优化：① 单击地图空白处不再弹出坐标菜单（误触频繁），仅长按弹出；② 修复搜索反馈缺失——`MapViewModel.messages` 消息流此前未在 UI 收集，搜索「未找到结果」及导入/删除/保存等提示全部不显示，现统一接入底部轻提示 |
| 1.5.0 | 2026-11 | 按需求：① 主界面移除红色「!」按钮、线路漫游改为仅播放中高亮；② 左下角电压图例显示各电压等级线路条数（新增 `VoltageStats` + 5 项单测）；③ **彻底删除位置共享**（App 前台服务 / WebSocket / 保活 / 开机自启 / 后台与通知权限 / WS 地址配置，以及 NAS 服务端 `/ws/location` 与 flask-sock 依赖），定位仍用本机真实 GPS；④ 帮助主文档改为 App 内置离线页（替代跳转外部网址）；⑤ 设置新增「关于应用 / 检查更新」（GitHub Releases API + `VersionCompare` 6 项单测）。148 项单测通过 |
| 1.4.1 | 2026-11 | 修复沉浸式（edge-to-edge）布局下设置类页面顶部按钮被系统状态栏遮挡、无法点击的问题：`SettingsPanel` / `ServerSettingsScreen` / `CustomMapSourceScreen` / `DataSyncScreen` / `ServerFilesScreen` / `LayerPanel` 与照片查看器关闭按钮统一补 `statusBarsPadding()`；「服务器文件」页的顶部「批量选择」改为醒目按钮、内容区增加第二个多选入口、多选时整行可勾选、批量导入按钮加大点击区域；137 项单测通过 |
| 1.4.0 | 2026-11 | 线路 / 专题图层支持勾选批量删除（二次确认）；服务器文件可勾选多个一键导入为线路或图层、批量删除；服务器导入线路时线路名默认取文件名并自动识别电压等级（新增 `ServerImportNaming` 与 8 项单测）；打包默认服务器地址改为 `192.168.1.12:8902` 单端口，NAS 侧 `PMS_PORT` 同步对齐；137 项单测通过 |
| 1.3.1 | 2026-11 | 按需求移除演示 / 测试用定位功能及其全部代码、设置入口、地图点选与单测；定位、位置共享、巡检轨迹统一使用真实 GPS；128 项单测通过 |
| 1.3.0 | 2026-11 | 服务器原始文件库（直接加载 NAS 上的 KML/KMZ/GeoJSON/GPX/SHP，可导入为线路或图层、可上传/删除）、全量线路/图层导出导入（无损备份 JSON + 通用 GeoJSON）、NAS `/api/files` 系列接口与 `file_cli.py`、`GeoJsonExporter` / `ServerFileRepository`、133 项单测 |
| 1.2.0 | 2026-11 | 自定义地图源 / 地图服务器（可叠加、可设主底图）、自定义图层新建与逐层显示开关、NAS 数据同步（上传 / 下载 / 本地 JSON）、Room v4 迁移 |
| 1.1.1 | 2026-11 | 服务器地址改为运行时可配置（设置页填 NAS 主地址 → 测试连接 → 自动填充三地址）、PMS 请求动态改写、瓦片/WS 地址即时生效并自动重建底图；新增 NAS 自建服务部署工程 `nas-server/`（Docker Compose + 台账 API + 位置共享 + 瓦片服务） |
| 1.1.0 | 2026-11 | 区域名称 3 级起直接显示（边界线也纳入）、业务点位名称统一收进 12 级起的独立层、主界面按钮/搜索栏/提示条改浅米色、杆塔图标低缩放跳过绘制 |
| 1.0.18 | 2026-11 | 取消自动跟随与常驻经纬度/精度状态条：打开 App 不再抢镜头，定位按钮改为单次居中，拖动地图不再弹「已退出跟随」 |
| 1.0.17 | 2026-11 | 无名称的专题区域改用备注首段作标注（行政区划不再空白）、点击区域信息卡标题回退备注、图层面板与电压图例改为浅米色 |
| 1.0.16 | 2026-11 | 行政区划名称解析修复（`ExtendedData`/`SimpleData`）、点击区域查看 KML 备注与扩展属性、图层导入条改为列表顶部全宽、影像图层支持相册批量导入 |
| 1.0.15 | 2026-11 | 7 个业务图层开放导入与编辑、新增 SHP 格式、区域名称不显示问题修复、专题线批量转线路、要素支持修改所属图层 |
| 1.0.14 | 2026-11 | 区域名称/备注可开关显示、批量调整区域透明度、线路上显示线路名称、名称按缩放分级显示以降低卡顿 |
| 1.0.1 – 1.0.13 | 2026-11 | 过程迭代版本：图层渲染、导入流程、搜索与绘制细节修正，改动并入上述条目 |
| 1.0.0 | 2026-11 | 首个完整版本：底图/图层/搜索/绘制/导入/位置共享全链路 |
