# Life Timer 开发交接

## 当前交接 · 2026-12-16

手机 `app` v0.13.2（19），相框 `frame` v0.13.0（4）。两端从 `shared` 引入共用代码。`-PsideBySide` 用于手机试用包。绘图、家庭分享和相框展示依赖另行部署的网关，离线体验不需要设备凭据。

- `RoamScreen.kt` 和 `RiverScreen.kt` 管理长河、日历与旧梦想原稿的导航。`RoamNavigationTest` 验证实际 Compose 页面和返回路径。
- `FamilySession.kt` 管理直连操作和状态刷新。`DirectSessionTest` 验证通信中断后只查询状态，成功刷新后清除警告。
- 本地测试加 `-PsimulateAndroid` 可运行 Robolectric。参见[验收记录](VERIFICATION.md)和[备份格式](BACKUP_FORMAT.md)。

## 历史交接 · v0.9.0

双端均为本地试用版。参见[方案 §6.9](LifeTimer-Plan.md)、[试用步骤](README.md)、[验收记录](VERIFICATION.md)和[开发日志](DEVLOG.md)。手机 Room v3 与 ZIP v2 沿用前版，配对状态仅保存在各端本机偏好中。`FramePhonePair.kt` 管理手机操作，`FrameActivity.kt` 管理相框确认。两端共用 `FramePairCode.kt` 和 `FramePairState.kt`。首组应用有效期 10 分钟。每次重新生成都会递增序号，达到 999 后需两端解除并重新配对。

```sh
python3.12 -m unittest discover -s tests -p '*_contract.py'
./gradlew -PsideBySide :app:testDebugUnitTest :frame:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :frame:assembleDebug
./gradlew -PsideBySide -PsimulateAndroid :app:testDebugUnitTest
./gradlew -PsideBySide :app:lintDebug :frame:lintDebug
```

保留两套测试报告。下一步关注回执长度、重新生成后的误操作、两端分别解绑的可理解性。当前数字协议不能承载私密内容。

## 历史交接 · v0.6.0 离线相框试用

`:frame` 构建独立 APK `org.lifetimer.frame`。手机入口在 `FramePhone.kt`，两端使用 `shared/` 内同一绘图和五位设置码。相框入口通过本机文件选择器或手输接收，预览确认后保存。后续配对和展示授权见方案 §6.5。

## 历史交接 · 2026-12-14 · v0.5.2（9）

从公开提交 `56127c6` 分出。重点检查档案保存、目录合并及 ZIP 恢复的一致性。Room 保持 v2。若旧数据已出现冲突，先保留原文件与已有备份，核对提示的记录后再试。见[验收记录](VERIFICATION.md)。

## 上一版交接 · 2026-12-14 · v0.5.1（8）本地试用版

从 `92b198c` 分出，见[项目方案 §6.6](LifeTimer-Plan.md)与[验收记录](VERIFICATION.md)。`CalendarEngine.Target.anniversaryAt` 按当地日期判断。`AnniversaryPhotos.kt` 和 `MemorySources.kt` 负责照片授权、来源校验和变更撤销。`AnniversarySettings.kt` 提供逐张选择，`AnniversaryReader.kt` 提供重看及原文阅读。照片直接复用已有手记，未加入相框端和新传输路径。原有文字回忆只读取文字。Room 保持 v2。

使用 Python 3.12 运行 `python3.12 -m unittest discover -s tests -p '*_contract.py'`，随后按下文运行两套 Gradle 测试。模拟器测试关注从旧版多图手记升级后，首页默认隐藏、点击才看、开关与选图都生效、撤销及修改后不自动重授。

## 上一版交接 · 2026-12-14 · v0.5.0（7）本地试用版

基于 `3ffced7`，见 [验收记录](VERIFICATION.md)。`HarborModel.kt` 决定日期进度和灯光，`HarborDrawing.kt` 绘制岸景，`HarborEditor.kt` 管理预览和显式保存，`HomeMemory.kt` 按事件保存本地偏好。按 `python3.12 -m unittest discover -s tests -p '*_contract.py'` 验证页面接线，再按下文执行 Gradle。`tests/m5_contract.py` 属于此次首页改动。Room 仍为 v2。

[项目方案 §6.4 和 §6.5](LifeTimer-Plan.md) 记录了已确认的相框方向。相框是独立应用，手机负责设置并同步展示内容。当前只交付手机首页样式。照片选择、相框配对、跨设备同步验收和网关开发按各自阶段推进。

## 上一版交接 · 2026-12-14 · v0.4.0（6）本地试用版

已通过本地构建和设备验证，范围见[验收记录](VERIFICATION.md)。时光页和湖景在 `MainActivity.kt`，场景分时在 `LakeScene.kt`，授权与轮换在 `HomeMemory.kt`、`MemorySources.kt`，设置与阅读在 `HomeControls.kt`。`Store.kt` 的写入代理负责使授权失效，Room 仍为 v2。`tests/m4_contract.py` 属于本次首页测试。跨设备与网关仍待验收或开发。

## 上一版交接 · 2026-12-14 · v0.3.0（5）本地试用版

从 `local/lifetimer-0.3` 的 `86fdfc9` 接续。该提交修复了 P20 横屏输入时的表单遮挡。旧交付文件 `LifeTimer-0.3.0-source.zip` 中的 `Forms.kt`、`MainActivity.kt` 和 `VERIFICATION.md` 仍对应 `01539f4`。如需重建 P20 修正版，使用仓库中的修复后代码。下一次交付一起核对 APK、源码和验收记录。

- **已验证**　[验收记录](VERIFICATION.md) 顶部的补测结果优先于下方历史交接。主机含 Robolectric 共 67 项通过。P20 已验证横屏输入、旋转、1.5 倍字号、覆盖安装保留数据和授权，以及隔离目录 Markdown 手动双向往返。Mate40 用户反馈功能正常、主题满意，长期新鲜感不足。
- **仍待验收**　M1 已可离线使用。M2 多图和回看已实现，寿命选项未启用。当前版 P20 多图备份恢复、目录照片往返与异常中断恢复待补测。M3 手机与 Mac 的 LiveSync 传播、冲突和恢复尚未验收。M4 网关尚未实现，M5 发布验收未完成。未接入正式 Vault。
- **后续开发**　[方案](LifeTimer-Plan.md) 第 6.1 节的方向已确认。[原型](LifeTimer-0.4-Prototype.html) 已制作，布局暂用日期下方一句原文和来源，尚无单独评审结论。原生试用副本从本版分出，分支 `local/lifetimer-0.4`，工作区 `../LifeTimer-0.4.0-local/source`（相对原 0.3 仓库）。保留原里程碑，未授权发布或操作正式数据。

## 历史交接 · v0.3.0（versionCode 5，M3 源码阶段）

2026-12-14。从本工作区 0.2.5 继续，仅实现本地专属目录路径。Room 仍为 v2，未改表、签名、SDK 路径或权限清单。没有 Git 写操作、设备命令、网络、真实 Vault 或 M4。

- **入口与文件契约**：「我的」的 `SyncButton` 区分绑定、预览与确认。`LocalSyncTree` 只接受系统外部存储提供方名为「人生计时器」的子树，持久保存读写授权；按直接子文档清单和固定相对路径核对 ID，不走文件系统绝对路径。支持的目录和上限见 README。
- **三方与隔离**：`Archive.documents` 供 ZIP 和 M3 共用；`SyncMerge` 用 `BackupMarkdown` 解析、按 `lt_id` 比较规范字段，再对原文件定点替换。先按字段决定，再对完整目标校验引用。显式回收不删除文件；普通笔记、可隔离的不支持 YAML、无引用图片不清理。冲突选择保留在本次预览，不自动采用默认版本。
- **提交点**：`DirectorySync` 在应用私有目录按树 URI 分开存基线、暂存目标、操作前文本与摘要。共用恢复锁。确认时重扫，逐文件比较旧摘要、校验写后摘要；图片先于 Markdown，Room 行在单一事务写入。完整目录及本机回读后才发布基线。中断后只接受旧值或预期新值；第三种内容拒绝自动恢复。取消暂存保留双方私有副本，不回滚已写目录。冲突副本没有自动清理，界面显示最近一份；卸载会丢失私有副本和基线。
- **明确边界**：SAF 没有跨文件事务或原子比较交换；最后一次读取与写入之间的外部并发不能完全排除，勿让另一写者同时操作。退出暂存后须人工核对被截断的文件。照片按既有 ID 和摘要验证，不跨不同 ID 做内容去重。复杂多行 YAML、附件 ID 碰撞、失去权限、语义不一致均不猜测。基线不含设备间向量时钟或删除时间，也不传播硬删除。
- **下一步（协调者）**：先运行 `python3 tests/m2_contract.py`、`python3 tests/m3_contract.py`；再依次运行 `./gradlew --offline :app:testDebugUnitTest`、`./gradlew --offline -PsimulateAndroid :app:testDebugUnitTest`，分别保存报告。重点检查 `SyncRoundTripTest` 和 `DirectorySyncTest` 中的真实合成目录、Room、新库带图导入、改名和写故障恢复。本阶段两条 Gradle 命令均在编译前被沙箱拒绝；不得以旧报告认定通过。宿主机验证前不要用于真实数据。

## 历史交接 · v0.2.5（versionCode 4）

2026-12-14，基于 `abf0dca`。本阶段仅交付工作区源码，未写 Git，未接触签名、SDK 路径或设备。**不能以 0.2.1 的验证报告认定本版通过。**

- `History.kt` 统一出生周起点、周年年龄和足迹筛选；`Pages.kt` 实现周格、按月足迹、详情相册与手记编辑。`MainActivity.kt` 分开保存周历、常规足迹、周筛选足迹的位置。闰日生日在平年按 2 月 28 日计周年，与默认年龄节点一致。
- `Store.kt` 注册 `MIGRATION_1_2`，只给原表追加 `Moment.cover`、`Entry.album`、`Entry.deleted`。不改数据库名、旧图名或 v1 schema；不使用破坏性重建。回收、解除上级、固定相对日期在同一事务中完成；不会删除关联媒体。用户已单独回收的手记不会因恢复事件而被误恢复。
- `Album.kt` 提供顺序与图注编解码；新选原图先留在私有草稿目录，确认后通过 `RestoreRoom.record` 安装，失败可重试。旧 `picture` 不必复制或重命名。缩略图只在缓存，不能作为恢复源。ZIP 版本及读写规则见 [备份说明](BACKUP_FORMAT.md)。
- 宿主机先运行 `python3 tests/m2_contract.py`，再**依次**运行 `./gradlew --offline :app:testDebugUnitTest`、`./gradlew --offline -PsimulateAndroid :app:testDebugUnitTest`，每次单独留报告。使用已有离线 Robolectric 镜像。让 KSP 生成并核对 `app/schemas/org.lifetimer.app.LifeDb/2.json`，核实 `1.json` 未变；本阶段未冒充 KSP 生成 schema。
- 优先复核 `M2RestoreTest`（真实 v1 DDL 的合成库 → Room → 回收 → ZIP → 新库 → 恢复）以及窄屏/大字体下的周历返回、多选照片、缺图重试和编辑器重建。不使用真实记录做写入验收；不接入同步。

## 历史交接 · v0.2.1（versionCode 3）

2026-12-14。从 `266c943` 的 v0.2.0 试用版源码继续，在原工作区修改，未写 Git。Room v1、数据库名、标准包和 `.trial` 后缀不变，未接触签名或 SDK 配置。交付的是源码，不是已验收的安装包。

- `Snapshot.validateLinks` 统一保存、导出和解析时的关联深度。备份允许保留因缺生日暂不能求日期的非活动自动年龄节点，不给它补造生日。`profileChanges` 按所属人物和模板找回原行。`RestoreRoom` 逆导出顺序插入新手记，与 DAO 的同日 `rowid DESC` 配套。
- 导出读取事务内的快照；`Archive.write` 完成 ZIP 和目标流关闭后才执行成功回调。最近导出时间在应用私有偏好中，不进入 ZIP，不修改 Room。恢复和导出失败会提示下一步操作。
- 新选图使用临时读取权，`EditSession` 在独立草稿目录保存有界副本；替换、放弃和保存后清理。冷启动仅清除无检查点的遗留照片目录，不扫描或撤销其他权限。已保存检查点的旧 URI 草稿仍可重试或重新选图。
- `ForegroundClock` 在恢复前台时读取系统时间和时区，并订阅前台时钟广播。生活周历、公式和事件详情读取相同时间。`ActionRow` 和可滚动布局用于小屏操作。
- 下次在可写的离线 Gradle 环境中依次运行 `./gradlew --offline :app:testDebugUnitTest`、`./gradlew --offline -PsimulateAndroid :app:testDebugUnitTest`，分别留存报告。优先复核内存 Room 的连续观察测试、时钟广播、窄屏 200% 字体与系统文件选择器，然后再决定是否构建同签名试用包。不要用真实数据库做写入验收。

## 历史交接 · v0.2.0 本地测试版

2026-12-13。以 `main` 的 `b81a3a1` 为基线，versionCode 2。保留 Room v1，改动在工作区，包含新增源码和测试。接手时先查看 `git status -sb` 和未跟踪文件。本地验证见 [验收记录](VERIFICATION.md)。下方 v0.1.0 交接作为历史资料保留。

- `Editing.kt` 处理自动时间校正和档案影响预览，`EditDraft.kt` 管理编辑草稿。`Store.kt` 校验活动依赖，已回收的上下级可一起保留，重新启用时要求依赖有效。
- 备份格式、上限及示例见 [BACKUP_FORMAT.md](BACKUP_FORMAT.md)。从 `ArchiveButton.kt` 进入，经过 `BackupZip`、`BackupMarkdown` 和 `BackupPreview`，确认后共用当前 Room 实例。`BackupFiles` 写入前留标记，启动时按已提交的照片引用清理中断残留。手机上硬链接曾报 AccessDeniedException，现采用同目录临时文件、校验与无覆盖移动。
- JDK 17、SDK 35、Build Tools 35.0.0、Gradle Wrapper 8.9。按顺序执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`、`./gradlew -PsimulateAndroid :app:testDebugUnitTest` 和 `./gradlew -PsideBySide :app:assembleDebug`。先另存报告和 APK，同一目录不要并行启动多个 Gradle 编译。
- 原手机 APK 与本地调试签名不同。保留旧版和原有数据。试用包可并存，后续更新继续使用同一密钥和试用包名。签名前不要假定 CI 调试密钥连续。不要提交密钥或 local.properties。
- 最终试用包已在真机保留数据覆盖更新。系统文件选择器、重复导入预览与关闭、飞行模式强停重开及两项独立真机测试通过。试用库已有用户数据，后续写入测试继续用隔离库。待复测项包括全新记录确认后界面刷新、跨时区和大字体。正式 Vault、LiveSync 及网关均未接入。

## 历史交接 · v0.1.0

更新于 2026-12-13，代码基线为 main 的 `3610b9b`，Android 版本为 0.1.0（versionCode 1）。本文面向首次克隆仓库的开发者和编码 Agent。接手时先执行 `git status -sb` 和 `git log -5 --oneline`，若已有后续提交，先核对本文之后的变化。

**当前可以试用离线版。** 接手后先复现构建、核对 CI 和真机数据持久性。没有测试手机时，可独立开发下文的只读笔记解析器。尚无可连接的同步服务，也不需要真实知识库。

## 从干净检出开始

准备 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0，设置 `ANDROID_HOME`。使用仓库自带的 Gradle 8.9 Wrapper。首次解析依赖需要网络。Windows 将 `./gradlew` 换成 `gradlew.bat`。

```sh
./gradlew --version
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
# 另跑 Android 模拟测试，首次需下载 Robolectric 镜像
./gradlew -PsimulateAndroid :app:testDebugUnitTest
```

- 在第二条命令后查看 `app/build/reports/tests/testDebugUnitTest/index.html`。第三条命令会更新同一份报告。APK 在 `app/build/outputs/apk/debug/app-debug.apk`。
- [验收记录](VERIFICATION.md)记载原始离线版构建成功，14 项普通测试和 2 项 Robolectric 测试通过。随后两次提交只改了工作流和依赖解析。已用已有编译产物重跑 14 项普通测试，全部通过。当前环境限制 Gradle 创建本地套接字，尚未从干净检出复验最新构建。
- 检查 [Actions](https://github.com/icyhy/life-timer/actions) 对应提交的结果。此前依次遇到 sdkmanager 路径和 KSP 插件标记解析失败。`929f416` 改用 SDK 内绝对路径，`3610b9b` 在 [settings.gradle.kts](settings.gradle.kts) 直接解析 KSP 实现模块并增加 Maven Central 镜像。最新远端结果未核实。若仍失败，先定位首个失败步骤及依赖坐标，保留 Kotlin 2.0.21 与 KSP 2.0.21-1.0.28 的配套关系。
- [工作流](.github/workflows/android.yml)只运行普通测试、构建并上传调试 APK。模拟测试、真机回归和正式发布均未自动化。不同调试签名不能直接覆盖安装，切勿为调试清除有真实数据的应用。

## 已交付与缺口

[README](README.md) 提供用户操作路径。[完整方案](LifeTimer-Plan.md) 第 6 节定义里程碑和验收目标。[交互原型](LifeTimer-Prototype.html) 仅用于对照设计。

| 阶段 | 当前实现 | 仍需完成 |
| --- | --- | --- |
| M0 方案 | 已评审，确定先离线、再本地目录、再网关 | 变更时间语义或同步边界时同步更新方案 |
| M1 单机 | 人物、分类、自动节点、日期校正、相对事件、置顶和事件回收站已实现 | 真机飞行模式重启、跨时区和覆盖升级回归 |
| M2 回看 | 周历、里程碑、进度、公式、图文手记和海报预览已实现 | 旋转会丢未保存表单。每条手记只支持一张图。周格跳转、手记回收站、相册及寿命选项尚缺 |
| M3 本地 Vault | 可通过系统文件选择器创建 Markdown 和照片 ZIP | 无导入、持久目录授权、基线、合并及 LiveSync 往返验证。ZIP 不能直接恢复数据库 |
| M4 网关 | 仅有设计 | Mac mini 服务、配对、断网重试、冲突恢复和模式切换 |
| M5 开源交付 | GPL-3.0-only、源码、构建说明、验收记录及调试工作流 | 补充示例笔记、隐私说明、第三方许可清单、网关部署文档和发布验证 |

## 从哪里改

生产代码位于 [org.lifetimer.app](app/src/main/java/org/lifetimer/app)，项目只有一个 Android 应用模块。

| 修改目标 | 入口和回归重点 |
| --- | --- |
| 界面与编辑 | MainActivity.kt、Pages.kt、Forms.kt。先用虚构人物走通 README 的高考示例。编辑页旋转恢复要覆盖输入值和未保存状态 |
| 持久化 | Store.kt 中的 LifeViewModel、Snapshot、LifeStore 和 LifeDb。检查 saveProfile、saveEvent、setState 事务。自动节点不能重复生成、覆盖手动校正或复活已移除节点 |
| 数据结构 | Room v1 含 Profile、Category、Moment、Entry、Statistic。变更时保留 [v1 schema](app/schemas/org.lifetimer.app.LifeDb/1.json)，新增迁移和旧库升级测试，避免破坏性重建 |
| 时间与公式 | CalendarEngine.java 和 Expression.java。区分自然日与精确时刻，保留估算精度、时区和相对依赖校验。公式只允许受限表达式 |
| 导出与分享 | Archive.kt 写 ZIP，Poster.kt 生成分享图。ZIP 包含人物、回收站和原图，可能带定位元数据。海报不应泄露这些信息 |
| 测试 | [普通测试](app/src/test/java/org/lifetimer/app)覆盖日历、依赖、公式和归档。[StorageTest.kt](app/src/simulation/java/org/lifetimer/app/StorageTest.kt)覆盖模拟启动与 Room 重开 |

## 下一次开发建议

### 先补齐离线验收

按 [真机清单](VERIFICATION.md#真机回归清单) 执行。用虚构孩子档案生成高考，手动校正考试日，添加提前 100 天的里程碑，修改生日和考试日，分别检查校正保留与联动重算。写入带图手记，在飞行模式下强停、重开并导出，核对正文、附件和回收站。记录设备、Android 版本、提交、通过项与失败复现步骤。没有真机时保留未验证标记。

### 可独立提交的 M3 第一步

目标是让现有导出文件可以被安全识别和预览。先实现纯 Kotlin 只读解析与测试，不申请目录权限、不写 Room、不连接真实 Vault。

1. 从 ArchiveTest.kt 和 Archive.kt 生成虚构事件样本，对照方案第 5.2 节。核对实际导出的字段、类型及空值，尤其是 lt_id、lt_type、lt_precision、lt_people、lt_anchor 与 lt_parent。以稳定 ID 关联，不能依赖文件名。
2. 分开返回可识别记录、忽略的普通笔记和待处理问题。重复 ID、非法日期、未知高版本、声明类型却缺少 ID 的记录要可定位。保留未知属性、正文和双链，禁止静默改写。
3. 验收时覆盖中文与引号、改名仍识别、相对日期、重复 ID、未来版本及普通笔记。重复扫描结果一致，源文件字节不变，现有测试继续通过。
4. 之后接入 Android 系统目录选择器及持久授权，仅在独立测试子目录做只读预扫描和差异预览。用户确认后再写。用共同基线、本机和目录三方比较，冲突保留双方，写失败不推进基线。空目录、断网或授权失效不得触发删除。
5. 用测试目录验证手机与 Mac 双向传播、并发修改和恢复后，再推进 M4。同一知识库同一手机只启用一种同步路径。不直接操作 LiveSync 数据库，不改既有知识库规则、插件配置和无关笔记。

每次交接更新本文的基线、已验证结果、尚未解决的问题及下一项可验收任务。测试记录放入 VERIFICATION.md，用户可见变化写入 README。不要提交调试密钥、个人数据、真实照片或本机 SDK 路径。
