# Makam Tuner（`com.daishu.makamtuner`）竞品痛点台账、区域习惯适配与产品优化文档

> **数据来源**：基于内部竞品库（3 款土耳其/中东头部 Bağlama & Oud 调音器 App 共 **480 条**真实用户评论抽样，其中 ≤3 星差评 **201 条 / 41.9%**）及真实乐器物理特性梳理。  
> **文档目的**：将“为什么用户会给竞品打 1 星”和“土耳其/德籍土裔/阿拉伯乐手的真实用琴习惯”沉淀为可逐项跟踪解决的产品需求台账，并记录 `makam-tuner-android` v1.1 的落地优化与待验证事项。

---

## 一、竞品样本总览（真实市场基线）

| 竞品 App | 样本市场 | 商店总评分数 | 抽样评论数 | ≤3 星差评数（占比） | 核心口碑崩塌点 |
|---|---|---:|---:|---:|---|
| **Saz Tuner - Baglama Akort App** | `tr` | 16,784 | 371 | 148 (**39.9%**) | 调断琴弦、读数卡死拧错弦、强制插屏广告、需单手反复点参考音 |
| **Baglama,Cura,Saz Tuner** | `tr` | 2,545 | 59 | 45 (**76.3%**) | “无试用先付费”、买断变限时、过松仍提示松弦、Alt 弦根数画错 |
| **Oud Tuner: Cümbüş & Tanbur** | `tr` | 4,386 | 50 | 8 (**16.0%**) | 实用调音全部付费锁定、扬声器回灌麦克风、录音卡顿失灵 |
| **合计** | `tr` | **23,715** | **480** | **201 (41.9%)** | **平均 4 成以上评论在抱怨安全、信任与基本可用性** |

---

## 二、竞品十大真实客户痛点台账（PP-01 ～ PP-10）

> 下面每条痛点均附带真实评论原话（含星级与日期）、根因诊断以及我们的解决状态，方便后续逐一核对与真机复测。

### PP-01：调断 0.18mm 细钢弦（第一大毁灭性痛点）
- **证据频次**：`Saz Tuner` 中直接提及断弦/过度拉紧/放松误导 **38 次**（33 条为 ≤3 星差评）。
- **真实用户原话**：
  - *(1★ 2026-08-21)* “Gösterilen ayarı yapıcam diye teli kopardım düzgün yapmicaksanız neden uygulama yapıyorsunuz”（为了照着它显示的调音去调，把弦调断了…）
  - *(1★ 2025-09-21)* “O kadar kötü ki bağlamamın teli bu uygulama yüzünden koptu!”（太差了，我的 Bağlama 琴弦就因为这个 App 断了！）
  - *(1★ 2025-01-30)* “akort yapayım dedim bağlamanın iki teli koptu hiç memnun değilim”（想调一下音，结果两根弦断了）
- **根因诊断**：
  1. Bağlama 的 Alt Tel（底组主旋律弦）普遍采用 **0.18mm～0.20mm 超细钢丝**，极限张力裕度比吉他钢弦小得多，往往高出目标音 `+2.5` 个半音就已进入断裂区。
  2. 通用或粗放的 12 平均律调音器没有任何“细钢弦/新弦张力上限告警”，用户只看到“继续拧紧”提示便一拧到底。
- **我们的解决方案与状态**：`v1.0 已上线 + v1.1 强化`
  - 在 `MakamSafetyGuard` 中对 `isThinSteel = true` 弦组设置收紧后的安全阈值（常规 `+1.5 st` 预警 / `+2.5 st` 危险；新弦模式 `New String Mode` 进一步收紧至 `+1.2 st` 预警 / `+2.0 st` 危险），并触发 `DANGER_OVER_TARGET` 红色告警 + 震动防呆。

---

### PP-02：读数卡死 / 拧错弦轴（Wrong Peg）无察觉，拉足 10 分钟后断弦
- **真实用户原话**：
  - *(1★ 2025-09-02)* “Sakın indirmeyin bi halta yaramıyor denedim aynı şeyi gösterdi 10 dakika boyunca biraz daha gerdirince tel koptu”（千万别下！试的时候一直显示同一个读数，结果拧了 10 分钟还在紧，最后弦断了！）
  - *(1★ 2021-12-02)* “Kesinlikle kullanmayın sık sık sık diyor en sonunda tel koptu”
- **根因诊断**：
  - 新手拨的是 Alt Tel，但手拧的是 Orta 或 Üst 的木弦轴（或者相邻伴奏 Bam 弦产生了 ±12 半音倍频干扰）。调音器读到的音高毫无变化，却一直在说“继续拧紧（Sık）”，导致被拧的另一根弦毫无察觉地过载断裂。
- **我们的解决方案与状态**：`v1.0 (Bam 检测) + v1.1 本次新增 WRONG_PEG_NO_CHANGE`
  - **Bam 伴奏八度混淆检测**：±12 半音区间自动触发 `BAM_OCTAVE_CONFUSION`。
  - **拧错弦轴看门狗（`WRONG_PEG_NO_CHANGE`）**：在 `MakamSafetyGuard` 中监测连续样本，如果音高持续 **≥ 3.5 秒**几乎不动（波动 `≤ 0.15` 半音）且仍未到目标音高，立刻发出橙色告警与震动提示：“**可能拧错弦轴！音高没有变化，请确认手指拨弦与拧动的 Burgu 是否对应同一组弦**”。

---

### PP-03：弦已松到快从弦轴脱落，App 仍提示“继续放松（Gevşet）”
- **真实用户原话**：
  - *(5★ 2020-08-24，用户反讽吐槽)* “Tel yerinden çıkacak hala gevşet diyor ben anlamadım ben yapamamış da olabilirim”（弦都要从弦轴脱落了，它还在叫我放松…）
  - *(1★ 2018-10-24)* “Çok kötü ger yada gevşet yazmıyor bi yazıyo bi yazmıyor bağlamada tel kalmadı”
- **根因诊断**：
  - 木质摩擦弦轴（Burgu）一旦松过头就会彻底滑出锥孔；当频率跌到低八度杂音、空弦摩擦声或 `≤ -5` 半音时，竞品算法仍错误触发高八度误判或单向“Gevşet”。
- **我们的解决方案与状态**：`v1.1 本次解决 (EXTREME_FLAT_LOOSE)`
  - 在 `MakamSafetyGuard` 新增 `EXTREME_FLAT_LOOSE` 状态（`semitonesAbove <= -5.0`）：明确提醒用户“**弦已经极松（低 5 个半音以上），请先检查弦轴是否快滑脱，勿再盲目松弦，确认对应组别后逐步微紧**”。

---

### PP-04：调音中途弹窗/插屏广告强制打断
- **真实用户原话**：
  - *(1★ 2026-11-25)* “Reklam zırvalığı yüzünden akort edemiyorum”（因为破广告根本没法调音）
  - *(1★ 2026-09-08)* “Reklamlarda akort yapamaz hale geldik rezillik”（被广告搞到没法调音，太丢人了）
  - *(1★ 2018-11-02)* “Kullanacağımız düzeni para ile satıyorsan neden reklam alıyorsun.”（都要卖收费调式了为什么还要放广告？）
- **根因诊断**：
  - 调音属于高频“双手持琴”实时动作，全屏广告会直接打断听觉判断，引发极高比例的 1 星负评与卸载。
- **我们的解决方案与状态**：`v1.0 已坚持`
  - **永久零开屏广告、零插屏广告、零信息流弹窗**；靠 **Free + Pro** 透明变现，在品牌口碑上形成对竞品的降维打击。

---

### PP-05：付费墙欺诈感（“无试用先交钱” / 买断后突加时间限制 / 付费后打不开）
- **证据频次**：`Saz Tuner` 提及收费/付费墙 49 次（31 条差评）；`Baglama,Cura,Saz Tuner` 高达 **29 / 59 = 49.2%** 的评论都在骂付费陷阱！
- **真实用户原话**：
  - *(1★ 2026-11-30)* “Uygulamayı deneme şansınız bile yok. Para para para. Test etsem öderim ama ne olduğunu görmeden nasıl yani…?”（根本不给试用机会，只知道钱钱钱！让我先测测好用的话我会付钱，啥都没见到怎么付？）
  - *(1★ 2023-04-11)* “Daha önce satın almıştım zaman sınırı yoktu. Şimdi uygulamaya kafalarına göre zaman sınırı koymuşlar ekstra para istiyorlar”（以前买过是没有期限的，现在随便改规则加时间限制还要额外要钱！）
  - *(1★ 2024-05-26, Oud Tuner)* “Bütün işe yarayan şeyleri paralı yapmışlar, bari direkt paralı yapsaydınız insanları kandıracağınıza”
- **根因诊断**：
  - 竞品将基础 Kısa Sap / Uzun Sap 甚至标准调音也锁进付费墙，或强改旧买断用户权限、缺乏稳定的恢复购买机制。
- **我们的解决方案与状态**：`v1.0 已解决 + v1.1 补充土耳其本地化合理定价`
  - **永久免费核心清单代码级锁定**（`MakamEntitlementSnapshot.ALWAYS_FREE_CORE`）：Kısa Sap、Uzun Sap、Türk Udu、Arap Udu、4 层断弦保护、Rast/Uşşak、基础 Usul 节奏、零广告**永远免费**，让用户先免费用爽再升级 Pro。
  - **公开透明两档定价**：`Pro Yearly`（随时在 Google Play 取消）+ `Pro Lifetime`（**真正一次买断、永不加时间限制**），并在付费墙与设置页均提供一键 **Restore Purchases（恢复购买）**。

---

### PP-06：木质弦轴（Burgu）必须双手操作，无法频繁伸手点按参考音
- **真实用户原话**：
  - *(1★ 2025-07-01)* “Merhaba akort yapmam için sürekli ekrana dokunmam gerekiyor. Bir defa dokunsak art ardına ses verse olmaz mı”（你好，为了调音我必须不停地去点屏幕，难道不能点一次就连续自动发出参考音吗？）
- **根因诊断**：
  - 与吉他金属涡轮弦钮不同，Bağlama、Oud、Tanbur 多采用**无齿轮的木质锥形摩擦弦轴（Abanoz/Pelesenk Burgu）**：右手必须按住琴身并轻压着往里推转（边推边转才不会滑丝），左手控制琴颈或指板，根本腾不出第三只手每 1.5 秒点一次手机屏幕。
- **我们的解决方案与状态**：`v1.1 本次解决 (Hands-Free Auto-Repeat Pluck + Lock Chime)`
  - 新增 **一键连续循环拨弦（`🔁 Sürekli Çal` / Auto-Repeat Pluck）**：点一次自动每 2.2 秒循环发出当前选中弦组的逼真参考拨弦声，直到手动关闭或切换弦组。
  - 新增 **锁定提示音 + 轻震动（`playLockChime()`）**：用麦克风调准瞬间发出清脆双音“叮”提示声和轻触觉震动，眼睛不用一直盯着手机屏幕。

---

### PP-07：缺少按“琴箱尺寸 Tekne Boyu → Karar 调性”的直接引导 & 缺失关键调式/乐器
- **真实用户原话**：
  - *(2★ 2021-04-18)* “Sİ ve Do kısa sap bağlama akort ayarınıda eklermisniz”（能把 **Si** 和 **Do** 的短颈 Bağlama 调音加上吗？）
  - *(1★ 2019-02-16)* “Allah aşkına bağlamanın kralıdır la karar ama bir türlü yok ki düzeni ona göre akor yapalım”（看在老天份上 La Karar 是 Bağlama 之王啊，竟然没有！）
  - *(5★ 2017-02-03)* “38 tekne sazımı çok güzel ayarladım”（我把 **38 tekne** 的琴调得特别好）
  - **以及我们在 v1.0 自检发现的真实 Bug**：`MakamTunerScreen.kt` 之前切换 `Karar Transpose` 时只改了目标频率（Hz），但卡片和表盘上的音名 `D4`、唱名 `Re` 仍写死未变（用户下移 `-2` 到 `Do` 时屏幕还写着 `D4 (Re)`）！
- **根因诊断**：
  - 开发者按西方“半音移调（`-2 semitones`）”思考，而土耳其 Bağlama 乐手是按**琴箱长度（Tekne Boyu，单位 cm）→ 安全 Karar 音名（`Re / Do# / Do / Si / La`）**来选定调音高度的。琴箱越大弦长越长，如果不降 Karar 硬往高处拉，一定会断弦或拉伤面板。
- **我们的解决方案与状态**：`v1.1 本次全面解决`
  1. 修复动态移调显示 Bug：新增 `CourseTarget.transposedNoteLabel()` 与 `transposedSolfege()`，移调后所有界面与目标自动同步刷新为真实音名与土耳其唱名（例如 `-2` 时立即变成 `Do (C4)`）。
  2. 新增 **Tekne Boyu（琴箱尺寸）→ Karar 快捷选择器**：`38-39cm (Re)` / `39-40cm (Do#)` / `40-41cm (Do)` / `41-42cm (Si)` / `42cm+ (La)`，一键切换安全音高。
  3. 扩充高频呼声乐器预设至 **15 个**：新增 **Cura Bağlama**（高音小琴）、**Divan Sazı (Meydan)**（低音大琴）与 **İran Tar / Setar**。

---

### PP-08：乐器弦数认知错误（经典 7 弦 Bağlama 底层应为 3 根弦而非 2 根）
- **真实用户原话**：
  - *(1★ 2020-07-29)* “Bağlamada 7 tel var. Gerçek bağlamadaki en alttaki 3 lü tel grubu uygulamada 2 tel olarak görünüyor. Orta tellerde ise uygulama hata veriyor.”（Bağlama 一共有 7 根弦！真琴最下面一组是 3 根弦，你们 App 里居然显示成 2 根！）
- **根因诊断**：
  - 标准土耳其 Bağlama 为 **3 + 2 + 2 = 7 根弦**（Alt 组为 2 细钢 + 1 细 Bam 或 3 根主旋律弦；Orta 组 2 根；Üst 组 2 根），盲目全写成 `2 strings` 会立刻被专业琴手识别为“外行做的 App”。
- **我们的解决方案与状态**：`v1.1 本次修复`
  - 将 `MakamTheoryCatalog` 中所有标准/变调 Bağlama 预设的 `Alt Tel` 更正为 `stringCount = 3`（合计 **3 + 2 + 2 = 7 tel**），Cura 与伊朗 Tar 等按实琴保留 2/组。

---

### PP-09：扬声器回灌麦克风导致回声/误读，以及拨片起音（Tezene）瞬态抖动
- **真实用户原话**：
  - *(5★ 2022-09-28)* “Hoparlörden çıkan sesi mikrofondan alıyor yankıya düşüyor. Kullanılmaz”（把扬声器放出的声音又从麦克风收进去了，掉进回声循环，根本没法用）
  - *(1★ 2022-09-16, Oud Tuner)* “Ancak mikrofon hoparlor sesi gelmeye başladı”
- **根因诊断**：
  - 参考音/提示音播放时未暂停麦克风分析；且用拨片（Tezene/Mızrap）猛击金属弦的前 30～60ms 存在大量非谐波冲击噪声，极易导致频率指针乱跳。
- **我们的解决方案与状态**：`v1.1 本次解决`
  - **起音消抖（3-Frame Onset Skip）**：在 `MicrotonalPitchEngine` 中对刚起振的前 3 帧（约 69ms 瞬态冲击）跳过输出，等琴弦进入稳态谐波后再锁频，消除拨片冲击造成的指针乱甩。
  - **声学回声隔离（`micSuppressUntilMs` + 互斥管理）**：播放锁定提示音期间自动短暂屏蔽麦克风帧入队（340ms）；开启循环参考音、Karar Drone 或 Usul 节拍器时自动停麦，避免扬声器声音回灌麦克风死循环。

---

### PP-10：视障民间艺人（Âşık 传统）的屏幕朗读 / 无障碍支持刚需
- **真实用户原话**：
  - *(5★ 2026-11-17)* “Merhabalar. Uygulamayı kullanan görme engelli bir vatandaşım. Yorumlarımızı dikkate aldığınız ve VoiceOver kullanıcılarını unutmadığınız için çok teşekkür ederiz.”（您好，我是一位使用这款 App 的视障人士，非常感谢你们听取建议、没有忘记 VoiceOver 用户！）
- **文化洞察**：
  - 安纳托利亚民间说唱艺人（**Âşık / Ozan**，代表人物如 Aşık Veysel）中有着深厚的视障音乐人社群，他们高度依赖 **TalkBack / VoiceOver** 播报当前音名、偏差方向和断弦预警。
- **我们的解决方案与状态**：`v1.1 本次新增 TalkBack 完整语义`
  - 为主表盘音准读数、调整方向提示、安全防断弦横幅添加 `LiveRegionMode.Polite` 与清晰语义标签，并搭配 **锁定清脆提示音 + 震动**，实现“不看屏幕也能调准且不断弦”。

---

## 三、土耳其、德籍土裔与阿拉伯用户使用习惯深度适配

| 维度 | 目标用户真实习惯 | 工程落地设计 |
|---|---|---|
| **1. 记谱系统习惯** | 土耳其与阿拉伯琴手日常说 **“Re – Sol – La” 唱名（Solfej）**，极少习惯单纯欧美 `D – G – A` 字母；德籍二代土裔两者混用 | 默认 **唱名优先**显示（如 `Re (D4)`），并配一键开关切换为 `D4 (Re)` |
| **2. 琴箱选音习惯** | Bağlama 买回来先看 **Tekne Boyu（38 / 40 / 42cm）** 再定 Karar 音；长颈 / 短颈分属不同指法习惯 | 调音台直出 **Tekne Boyu → Safe Karar** 快捷标签，自动联动移调与正确唱名 |
| **3. 木轴物理人体工学** | 锥形木轴需要左手扶颈、右手“边推边拧”，无法单手频繁点屏幕 | **双手免接触模式**：`🔁 Sürekli Çal` 自动循环拨弦参考音 + 调准“叮”声提示 + 轻微震动 |
| **4. 节奏练习（Usul）刚需** | 土耳其/中东民谣与古典大量使用**非对称拍子**：`9/8 Aksak (2+2+2+3)`、`7/8 Devr-i Hindi (3+2+2)`、`5/8 Türk Aksağı (2+3)`、`10/8 Curcuna`、`4/4 Sofyan`、`2/4 Nim Sofyan`，普通西方节拍器“只会嗒嗒响”根本练不了 | 新增第 4 个主标签页 **Usul 东方节奏鼓点**：用 PCM 合成区分低沉 **DÜM（桶鼓中心低音）**、清脆 **TEK（鼓边高音）** 与柔和 **ka**，并支持 40–220 BPM 实时变速 |
| **5. 精细微调与乐派差异** | 土耳其古典（**53-TET Holdrian Koma**, ~22.64c）vs 阿拉伯（**24-TET Quarter-Tone**, 50c）；部分民间乐手习惯在标准上整体微偏 ±10c（`Custom Koma/Cent Offset`） | 保留 53-TET / 24-TET 一键切换；v1.1 正式在界面开放 Pro **±50 cent（±2.2k）微调步进器** |
| **6. 使用环境与隐私文化** | 常在茶馆（Kahvehane）、排练室、舞台后台低光环境使用；极度反感强制注册/上传录音 | 高对比度深色翡翠金表盘 + 离线即开即用 + 100% 本地 DSP + `values-ar` 完整阿拉伯语 RTL |
| **7. 分区域购买力（PPP）** | 土耳其本土对 `$14.99` 价格极敏感，而德国（150 万+土裔）和美欧接受度高 | Play Console 分区定价：**TR 本土 `₺129 / yıl` & `₺249 终身`**；DE/EU `14,99 € / 24,99 €`；US `$14.99 / $24.99` |

---

## 四、v1.1 优化执行清单与后续验证路线图

### 本次代码已直接落地的优化（P0 + P1）

| 优先级 | 优化项 | 修改文件 | 解决痛点 |
|---|---|---|---|
| **P0** | 修复 `Karar Transpose` 下音名与唱名静态写死 Bug，新增唱名优先切换 (`Re (D4)` / `D4 (Re)`) | `MakamTheory.kt`, `MakamTunerScreen.kt` | PP-07 |
| **P0** | Bağlama Alt Tel 弦数修正为真实 **3 根（3+2+2 = 7 tel）** | `MakamTheory.kt` | PP-08 |
| **P0** | 新增 **Tekne Boyu（38–42cm+）→ Safe Karar** 快捷标签 | `MakamTheory.kt`, `MakamTunerScreen.kt` | PP-01, PP-07 |
| **P0** | 新增 **拧错弦轴看门狗 (`WRONG_PEG_NO_CHANGE`)** 与 **极度松弦防滑脱 (`EXTREME_FLAT_LOOSE`)** | `MakamSafetyGuard.kt`, `MakamTunerScreen.kt` | PP-02, PP-03 |
| **P0** | 新增 **Hands-Free 连续循环拨弦 (`🔁 Sürekli Çal`)** + **锁定提示音 (`playLockChime`)** + **静音回声隔离 (`micSuppressUntilMs`)** | `MakamAudioIo.kt`, `MakamTunerScreen.kt` | PP-06, PP-09 |
| **P0** | DSP 增加 **3 帧起音瞬态过滤（Onset Skip）**，降低拨片撞击抖动 | `MicrotonalPitchEngine.kt` | PP-09 |
| **P1** | 新增第 4 个主模块 **Usul 东方节奏节拍器**（Düm / Tek / Ka 合成音色 + 6 种经典 Usul） | `MakamTheory.kt`, `MakamAudioIo.kt`, `MakamUsulScreen.kt`, `MainActivity.kt` | 留存与 Pro 转化 |
| **P1** | 扩充 3 个高频预设：**Cura Bağlama**、**Divan Sazı**、**İran Tar / Setar**（共 15 个预设） | `MakamTheory.kt` | PP-07 |
| **P1** | 界面正式开放 Pro **自定义 Cent/Koma 偏移微调（-50..+50c）** + **TalkBack 读屏语义支持** | `MakamTunerScreen.kt` | PP-10, Pro 价值 |
| **P2** | 更新 TR 本土参考价至 **₺129 / yıl · ₺249 终身**，并同步 4 语 `strings.xml`（EN / TR / DE / AR） | `values*/strings.xml`, `docs/MAKAM-PLAY-STORE-RELEASE-PACK.md` | PP-05, 区域转化 |

### 后续必须结合真机与市场的验证项（上线前/后）
1. **实琴声学 QA（Closed Testing 阶段必做）**：找一把 38/40cm 短颈 Bağlama 与一把 Bolahenk 土耳其 Oud，在真实房间回响与轻度背景噪声下实测 `0.18mm Alt Tel`、Bam 弦混淆告警、`C#2 (69.3 Hz)` 低音锁定速度与 `Sürekli Çal` 扬声器停麦稳定性。
2. **TalkBack 盲测**：开启 Android TalkBack 完整走一遍“选琴 → 选 Tekne → 开麦 → 听锁定提示音 → 防断弦告警朗读”全流程，验证播报顺序与简洁度。
3. **商店页视觉与 ASO 关键词落地**：用实机截图制作突出“53-TET Koma”“Tel Kopma Koruması”“9/8 Aksak Usul”“0 Reklam”的高对比度商店主图。
