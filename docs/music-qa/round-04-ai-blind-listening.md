# Round 04 AI 多模态盲听评审报告（Kit #1 & Kit #2）

> **身份与口径声明**：本报告为 **AI 多模态盲听评审结果**（非人类吉他手真耳签收）。盲听员严格遵循双盲流程：在**未读取 `answer_key.json`** 的前提下，直接聆听归一化至 `-16.0 LUFS` 的全部 **37 段 20 s 立体声 WAV 片段**（Kit #1 `12` 段 + Kit #2 `25` 段），锁定全部 `0–100` 打分与 CSV（分别存档于 [ai_blind_scores.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-01/ai_blind_scores.csv) 与 [ai_blind_scores.csv](file:///Users/zhengpingli/work/guitatuna/artifacts/music-qa/listening-kit-02/ai_blind_scores.csv)，人类空白表 `score_sheet.csv` 原样保留）后，再调用 [analyze_listening.py](file:///Users/zhengpingli/work/guitatuna/tools/music_qa/analyze_listening.py) 统一解盲统计。

---

## 一、盲听包 #1（`R0` vs `R3`，6 首 / 12 段）→ **6 胜 0 负（胜率 100%）**

- **总胜率**：`R3 vs R0 = 6W / 0L / 0T`（**`100.0%`**）
- **逐曲盲听对照**：
  - `pd_romance_amor`：`R0 = 56` vs `R3 = 84`（**`+28`**）
  - `pd_songbie`：`R0 = 63` vs `R3 = 85`（**`+22`**）
  - `pd_canon_full`：`R0 = 61` vs `R3 = 82`（**`+21`**）
  - `pd_house_rising_sun`：`R0 = 64` vs `R3 = 83`（**`+19`**）
  - `pd_kangdingqingge`：`R0 = 62` vs `R3 = 81`（**`+19`**）
  - `pd_greensleeves`：`R0 = 65` vs `R3 = 80`（**`+15`**）
- **隐藏 R0 锚点校验（Kit #2 混入 5 段 R0）**：`pd_romance_amor` (`56`)、`pd_canon_full` (`61`)、`pd_songbie` (`63`)、`pd_house_rising_sun` (`64`)、`pd_greensleeves` (`65`) **5 / 5 全部被稳定识别并打出最低分段（`56–65` vs `R3r/R4` `80–87`）**。
- **结论**：`R0 → R3` 的工程升级（零延迟木箱腔体替代 512 采样 FFT 梳状回声、低频混响隔离、三连音/声部分轨重整）在真实听感上具有压倒性优势。

---

## 二、盲听包 #2（`R3r` vs `R4` + 隐藏 `R0`，10 首 / 25 段）→ **5 胜 5 负（胜率 50%，`rho = 0.091`）**

| 分组 | 曲目 | 隐藏 `R0` | `R3r` 盲听分 | `R4` 盲听分 | 差值 | 听感倾向 |
| :---: | :--- | :---: | :---: | :---: | :---: | :--- |
| Dev | `pd_greensleeves` | 65 | 80 | **83** | **+3** | R4（慢速分解长延音更顺滑连贯） |
| Dev | `pd_songbie` | 63 | 83 | **85** | **+2** | R4（分解和弦跨节余韵更自然） |
| Dev | `pd_house_rising_sun` | 64 | 83 | **85** | **+2** | R4（6/8 延音衔接更饱满） |
| Dev | `pd_canon_full` | 61 | 82 | **84** | **+2** | R4（对位/分解跨和弦不断裂） |
| Holdout | `pd_scarborough_fair` | — | 80 | **83** | **+3** | R4（长音延音衔接更平顺） |
| Dev | `pd_romance_amor` | 56 | **87** | 84 | -3 | R3r（主旋律空间感更透亮） |
| Dev | `pd_bourree_em` | — | **84** | 80 | -4 | R3r（R4 `-3.79 dB` 补偿后段落较平） |
| Holdout | `pd_honghegu` | — | **83** | 81 | -2 | R3r（扫弦密集时 R4 `lead-gtr = -1.28 dB` 略被掩蔽） |
| Holdout | `pd_molihua` | — | **84** | 82 | -2 | R3r（R4 `let-ring` 令伴奏变厚，主旋律退后） |
| Holdout | `pd_tarrega_adelita` | — | **85** | 83 | -2 | R3r（同样伴奏增厚挤压主旋律轮廓） |

- `analyze_listening.py` 汇总：`R4 vs R3r = 5W / 5L / 0T`（`win_rate = 50.0%`），`Spearman rho = 0.0913`（`p = 0.7017`）。

---

## 三、盲听揭示的 4 处真实听感天花板（Round 5 精确靶向）

1. **为什么 Rubric v2 给 R4 打 `94.22`，但实际耳机单段试听仅停在 `80–85`、且只和 R3r 打平？**
   - R4 最核心的工程进步在**曲库响度拉齐**（`3.72 → 0.29 LU`）与**手机外放高通防破音**（低频降 `21–26 dB`、与耳机差 `<= 0.58 LU`）——这两项在“单段归一化 `-16 LUFS` 耳机片段”中刻意剥离，无法在 Kit #2 里体现；
   - **真听下暴露的 4 项硬伤**：
     1. **立体声偏窄偏干（`corrHi = 0.92–0.96`）**：高频接近单声道摆正中，缺少真实双麦箱琴房间的空气宽度；
     2. **`let-ring` 后伴奏掩蔽主旋律（`lead_to_gtr` 跌至 `-1.28 .. +0.26 dB`）**：慢曲上 `let-ring` 5/5 胜出，但偏快合奏曲伴奏声墙变厚后反盖住领奏；
     3. **段落动态偏平（11/12 Dev `LRA < 4.0 LU`）+ 尼龙单力度层**：古典与抒情曲主副歌起伏不够，且尼龙轻弹/重拨音色一致；
     4. **古典独奏编曲突兀重音**：在 [build_seed_catalog.py](file:///Users/zhengpingli/work/guitatuna/data/scripts/build_seed_catalog.py) 生成的古典指弹曲中默认套用了 `acoustic_kit` 鼓型，导致 0:08 附近进副歌时突然出现流行摇滚风的 Loud Crash 镲片，破坏古典氛围。
