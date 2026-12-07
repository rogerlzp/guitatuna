#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
方向 B1 · 公有领域 / 传统民谣 / 古典小品 / 原创和弦练琴曲扩展库（42 首）
与 famous_songs_db.py 中的 18 首纯净公版曲目合并组成 60 首零版权风险练琴曲库：
- 零基础两指/三指入门（Em/Am, C/G, G/D/Em/C, C/Am/Fmaj7/G）：14 首
- 进阶民谣 / 12 小节蓝调 / 3/4 华尔兹 / 6/8 民谣：14 首
- 古典尼龙指弹（prefer_nylon + 古典指弹自动路由 classical_solo）：8 首
- 尤克里里专区（instrument="ukulele", tuning_id="ukulele_standard"）：6 首

字段结构严格对齐 famous_songs_db.FAMOUS_SONGS_SPECS:
(id, title, artist, category, instrument, tuning_id, orig_key, arr_key, capo, bpm, time_sig, diff, tags, strumming_tip, sections, riff_notes, is_public_domain)
"""

PD_EXPANSION_SPECS = [
    # ==================== A. 零基础两指/三指入门与开放和弦（14 首） ====================
    (
        "pd_exp_horse_no_name_groove", "Em-D6 两指沙漠律动练习", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "Em", "Em", 0, 112, "4/4", 1,
        ["两指切换", "零基础入门", "免大横按"],
        "仅用 Em 与 D6(简化用 D/F# 或 Am) 双和弦切换，专注右手均匀下上扫弦",
        [
            ("入门双和弦 A", [("Em", None, "轻按五四弦保持呼吸"), ("Am", None, "双指平移下移一根弦"), ("Em", None, "回落开放空弦共鸣"), ("Am", None, "保持手腕匀速甩动")]),
            ("副歌强化 B", [("Em", None, "加重第一与第三拍"), ("D", None, "切入明亮三音高弦"), ("Em", None, "空弦收放自然"), ("Am", None, "稳拍收束")]),
        ],
        [(6, 0), (4, 2), (3, 0), (1, 0), (5, 0), (3, 2), (2, 1), (1, 0)], True
    ),
    (
        "pd_exp_ten_little_indians", "十个小印第安人 (双和弦儿歌)", "传统民谣 (公版)", "经典金曲",
        "guitar", "guitar_standard", "C", "C", 0, 108, "4/4", 1,
        ["双和弦", "亲子弹唱", "零基础"],
        "全曲仅 C 与 G7 两个基础和弦，适合第一周练习和弦交替",
        [
            ("主歌双和弦 A", [("C", None, "One little two little"), ("C", None, "three little kids"), ("G7", None, "Four little five little"), ("C", None, "six little friends")]),
            ("副歌推进 B", [("G7", None, "Seven little eight little"), ("C", None, "nine little stars"), ("G7", None, "Ten little singers"), ("C", None, "all in C")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (6, 3), (4, 0), (2, 0), (1, 1)], True
    ),
    (
        "pd_exp_frere_jacques", "两只老虎 / 雅克兄弟", "法国传统童谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 104, "4/4", 1,
        ["双和弦", "G调入门", "卡农轮唱"],
        "标准 G 与 D7 交替，前两小节拨响经典四度卡农旋律",
        [
            ("主歌轮唱 A", [("G", None, "Are you sleeping"), ("D7", "G", "Brother John"), ("G", None, "Morning bells"), ("D7", "G", "are ringing")]),
            ("副歌唤醒 B", [("G", None, "Ding dang dong"), ("D7", None, "Bell tones echo"), ("G", None, "Clean open chord"), ("G", None, "Ring to rest")]),
        ],
        [(6, 3), (4, 0), (3, 2), (6, 3), (3, 0), (2, 0), (2, 1), (1, 3)], True
    ),
    (
        "pd_exp_skip_to_my_lou", "跳到我这里 Skip to My Lou", "美国传统舞曲 (公版)", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 118, "4/4", 1,
        ["轻快扫弦", "双和弦", "免大横按"],
        "G 与 D7 欢快交替，可尝试『咚-嚓-咚-嚓』根音带扫弦",
        [
            ("主歌舞步 A", [("G", None, "Lou Lou skip to"), ("G", None, "my Lou tonight"), ("D7", None, "Lost my partner"), ("G", None, "what shall I do")]),
            ("副歌欢唱 B", [("G", None, "Skip skip skip"), ("D7", None, "to my Lou"), ("D7", None, "Keep steady beat"), ("G", None, "Back home to G")]),
        ],
        [(6, 3), (3, 0), (2, 0), (1, 3), (4, 0), (3, 2), (2, 1), (1, 2)], True
    ),
    (
        "pd_exp_three_chord_campfire", "C-G-Am-Fmaj7 篝火四和弦巡游", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "C", "C", 0, 86, "4/4", 1,
        ["万能四和弦", "免大横按", "分解扫弦"],
        "民谣出场率最高四和弦（用 Fmaj7 免横按），主歌 53231323、副歌扫弦",
        [
            ("主歌分解 A", [("C", None, "C调温暖起始"), ("G", None, "稳住六弦三品根音"), ("Am", None, "食指保留不动切小调"), ("Fmaj7", None, "开放一弦空灵承托")]),
            ("副歌扫弦 B", [("C", None, "饱满下扫打开声场"), ("G", None, "五级推高张力"), ("Am", None, "小调色彩转折"), ("Fmaj7", "G", "四五级回归 C")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (6, 3), (3, 0), (2, 0), (1, 3)], True
    ),
    (
        "pd_exp_g_canon_campfire", "G-D-Em-C 阳光民谣推进", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "G", "G", 0, 92, "4/4", 1,
        ["G调四和弦", "高频走向", "新手必练"],
        "练习食指与无名指在 G-D-Em-C 间的最小幅移动换把",
        [
            ("主歌分解 A", [("G", None, "G大调明快起拍"), ("D", None, "中音四弦空弦接 D"), ("Em", None, "两指按实开放六弦"), ("C", None, "顺滑落回四级大三")]),
            ("副歌明亮推进 B", [("G", None, "全琴共鸣扫弦"), ("D", None, "高音一弦点亮旋律"), ("Em", "D", "半小节干脆换把"), ("C", "G", "暖音回归")]),
        ],
        [(6, 3), (2, 3), (1, 3), (4, 0), (3, 2), (2, 3), (6, 0), (5, 3)], True
    ),
    (
        "pd_exp_d_a_g_country_road", "G-C-D 乡村三和弦弹唱", "Daishu Original Drill", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 98, "4/4", 1,
        ["三和弦", "乡村律动", "免横按"],
        "最经典 1-4-5 乡村大三进行，适合锻炼 G→C 的跨弦整齐度",
        [
            ("主歌乡村律动 A", [("G", None, "四拍稳健根音下扫"), ("C", None, "无名指跨五弦落点"), ("G", None, "回稳一弦高音"), ("D", None, "属和弦清晰停顿")]),
            ("副歌大合唱 B", [("G", None, "主和弦昂扬展开"), ("C", None, "四级明亮推升"), ("D", None, "切出强拍重音"), ("G", None, "干净收束")]),
        ],
        [(6, 3), (4, 0), (3, 0), (2, 0), (5, 3), (4, 2), (3, 0), (1, 2)], True
    ),
    (
        "pd_exp_kumbaya", "Kumbaya 篝火安魂民谣", "传统灵歌 (公版)", "欧美经典",
        "guitar", "guitar_standard", "C", "C", 0, 74, "4/4", 1,
        ["慢速入门", "三和弦", "零基础"],
        "74 BPM 从容分解，用 C / Fmaj7 / G 三和弦练习手指延音连贯",
        [
            ("主歌祈愿 A", [("C", None, "Someone singing softly"), ("Fmaj7", "C", "Gentle open voice"), ("C", None, "Hold each chord long"), ("G", None, "Prepare the lift")]),
            ("副歌合唱 B", [("C", None, "Echo through the night"), ("Fmaj7", "C", "Warm acoustic bed"), ("Fmaj7", "G", "Lift into cadence"), ("C", None, "Settle peacefully")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (4, 3), (3, 2), (2, 1), (1, 0)], True
    ),
    (
        "pd_exp_mary_lamb_finger", "玛丽有只小羊羔 (单音加和弦)", "传统儿歌 (公版)", "经典金曲",
        "guitar", "guitar_standard", "D", "D", 0, 102, "4/4", 1,
        ["D调双和弦", "单音旋律", "入门"],
        "前两小节在一弦和二弦拨出主题，主歌保持 D 与 A7 两指切换",
        [
            ("主题演奏 A", [("D", None, "一弦2品到空弦下行"), ("D", None, "保持一弦清晰音色"), ("A7", None, "食指中指轻按四二弦"), ("D", None, "快速回 D 和弦")]),
            ("齐唱收尾 B", [("D", None, "扫响四至一弦"), ("A7", None, "属七推进期待感"), ("D", "A7", "半小节紧接"), ("D", None, "明快收止")]),
        ],
        [(1, 2), (1, 0), (2, 3), (1, 0), (1, 2), (1, 2), (1, 2), (1, 0)], True
    ),
    (
        "pd_exp_yankee_doodle_gtr", "扬基歌 Yankee Doodle (基础分解)", "美国传统民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "C", "C", 0, 114, "4/4", 1,
        ["进行曲律动", "C/Fmaj7/G", "入门"],
        "四四拍弹性进行感，练习 C → Fmaj7 → G 的手型切换节奏",
        [
            ("行进主段 A", [("C", None, "清晰八分音符交替"), ("Fmaj7", "G", "高把位一弦点音"), ("C", None, "保持指尖独立"), ("G", None, "准备重复乐句")]),
            ("副歌队列 B", [("Fmaj7", None, "四级抬起气氛"), ("C", None, "稳稳落回主调"), ("G", None, "短促强拍点缀"), ("C", None, "整齐收拍")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (1, 1), (1, 0), (2, 3), (2, 1)], True
    ),
    (
        "pd_exp_o_susanna", "噢！苏珊娜 Oh! Susanna", "Stephen Foster (1848, 公版)", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 112, "4/4", 1,
        ["乡村切音", "G/D/C", "免横按"],
        "福斯特 1848 年公版名曲，加入轻快闷音切音体验乡村弹唱趣味",
        [
            ("主歌欢快 A", [("G", None, "I come from Alabama"), ("D", None, "with my banjo on knee"), ("G", None, "Going to Louisiana"), ("D", "G", "true friend to see")]),
            ("副歌经典 B", [("C", None, "Oh Susanna now"), ("G", "D", "dont you cry for me"), ("G", None, "Banjo bright and clear"), ("D", "G", "roll down the river")]),
        ],
        [(4, 0), (4, 2), (3, 0), (2, 0), (2, 3), (2, 3), (2, 3), (1, 0)], True
    ),
    (
        "pd_exp_camptown_races", "坎普敦赛马 Camptown Races", "Stephen Foster (1850, 公版)", "欧美经典",
        "guitar", "guitar_standard", "D", "D", 0, 116, "4/4", 1,
        ["D/A/G", "欢快切音", "零横按"],
        "D 调三和弦经典切音练习，锻炼四弦空弦 D 的清晰拨扫",
        [
            ("赛马前段 A", [("D", None, "Camptown ladies sing"), ("A", None, "Doo-dah doo-dah"), ("D", None, "Race track five miles"), ("A", "D", "Oh doo-dah day")]),
            ("冲刺副歌 B", [("G", None, "Gonna run all night"), ("D", None, "Gonna run all day"), ("D", "A", "Bet on the bay"), ("A", "D", "Win the race today")]),
        ],
        [(3, 2), (3, 2), (3, 0), (3, 2), (2, 0), (3, 2), (4, 0), (3, 0)], True
    ),
    (
        "pd_exp_a_d_e_rock_starter", "A-D-E 开放摇滚三和弦", "Daishu Original Drill", "欧美经典",
        "guitar", "guitar_standard", "A", "A", 0, 110, "4/4", 1,
        ["A大调", "三和弦", "切音律动"],
        "只用 A、D、E 三个免横按开放和弦练出饱满摇滚节奏",
        [
            ("节奏切音 A", [("A", None, "五弦空弦重低音推进"), ("D", None, "四弦空弦接清脆高频"), ("A", None, "大鱼际适度闷音"), ("E", None, "六弦全扫爆发")]),
            ("副歌释放 B", [("A", None, "全响强拍下扫"), ("D", None, "上扫带出三和弦"), ("E", None, "稳住五级张力"), ("A", None, "干净利落止音")]),
        ],
        [(5, 0), (4, 2), (3, 2), (2, 2), (4, 0), (3, 2), (2, 3), (6, 0)], True
    ),
    (
        "pd_exp_em_am_b7_minor_walk", "Em-Am-B7 古典小调起步", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "Em", "Em", 0, 82, "4/4", 1,
        ["Em小调", "和声小调", "免横按"],
        "新手解锁属七和弦 B7 的最佳练习：Em → Am → B7 → Em",
        [
            ("小调漫步 A", [("Em", None, "六弦开放深沉起音"), ("Am", None, "柔美四级小和弦"), ("B7", None, "四指三角开放 B7"), ("Em", None, "紧张解决回主音")]),
            ("情绪提升 B", [("Am", None, "四级起承叙事"), ("Em", None, "回归主调铺陈"), ("B7", None, "保持二弦一弦清晰"), ("Em", None, "悠长余韵结束")]),
        ],
        [(6, 0), (4, 2), (3, 0), (2, 0), (5, 0), (2, 1), (5, 2), (1, 2)], True
    ),

    # ==================== B. 进阶民谣 / 12 小节蓝调 / 3/4 华尔兹 / 6/8 民谣（14 首） ====================
    (
        "pd_exp_am_dm_e7_flamenco", "Am-Dm-E7 小调分解进阶", "Daishu Original Drill", "欧美经典",
        "guitar", "guitar_standard", "Am", "Am", 0, 84, "4/4", 2,
        ["小调分解", "E7导音", "进阶换把"],
        "A 和声小调经典进行 Am → Dm → E7，重点练 Dm 到 E7 的食指跨弦滑移",
        [
            ("小调主歌 A", [("Am", None, "五弦空弦引出沉静分解"), ("Dm", None, "四弦空弦与一弦1品"), ("E7", None, "六弦空弦配三弦1品导音"), ("Am", None, "回稳六线小调主音")]),
            ("西班牙热情 B", [("Dm", None, "加重一弦高音穿透力"), ("Am", None, "快速回位五三二弦"), ("E7", None, "切音加速推动"), ("Am", None, "饱满扫弦定音")]),
        ],
        [(5, 0), (3, 2), (2, 1), (1, 0), (4, 0), (2, 3), (1, 1), (3, 1)], True
    ),
    (
        "pd_exp_d_a_bm7_g_modern", "D-A-Bm7-G 现代卡农进阶", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "D", "D", 0, 80, "4/4", 2,
        ["Bm7免横按", "D调常用", "分解指弹"],
        "以开放 Bm7 替代横按 Bm，体验现代华语与英文流行的高级转位顺滑度",
        [
            ("主歌流动 A", [("D", None, "四弦起音明亮展开"), ("A", None, "控制二弦三弦并指"), ("Bm7", None, "免横按开放音色通透"), ("G", None, "六弦三品厚重承接")]),
            ("副歌展开 B", [("D", None, "大幅扫弦拉开动态"), ("A", "D/F#", "低音阶梯平稳衔接"), ("G", "A", "四五级情绪蓄势"), ("D", None, "清澈收拍")]),
        ],
        [(4, 0), (3, 2), (2, 3), (1, 2), (5, 0), (5, 2), (6, 3), (1, 2)], True
    ),
    (
        "pd_exp_12bar_blues_a", "12小节布鲁斯蓝调进阶 (A调)", "Daishu Original Drill", "欧美经典",
        "guitar", "guitar_standard", "A", "A", 0, 96, "4/4", 2,
        ["12小节蓝调", "属七和弦", "切音交替"],
        "使用 A7 / D7 / E7 三个属七和弦跑通标准 12 小节蓝调框架",
        [
            ("前八小节 Blues A", [("A7", None, "Bar 1-2: 一级属七铺垫"), ("D7", "A7", "Bar 3-4: 经典快速往返"), ("D7", None, "Bar 5-6: 四级蓝调张力"), ("A7", None, "Bar 7-8: 回到一级锚点")]),
            ("Turnaround 收尾 B", [("E7", None, "Bar 9: 五级最高张力"), ("D7", None, "Bar 10: 下行回落四级"), ("A7", "D7", "Bar 11: 半小节律动回环"), ("A7", "E7", "Bar 12: Turnaround 再启动")]),
        ],
        [(5, 0), (4, 2), (3, 0), (2, 2), (4, 0), (3, 2), (2, 1), (1, 2)], True
    ),
    (
        "pd_exp_12bar_blues_e", "12小节木吉他蓝调 (E调)", "Daishu Original Drill", "欧美经典",
        "guitar", "guitar_standard", "E", "E", 0, 92, "4/4", 2,
        ["E调蓝调", "B7属七", "乡村布鲁斯"],
        "六弦空弦 E 做强劲低音驱动，串联 E7 / A7 / B7 完整 12 小节框架",
        [
            ("蓝调开篇 A", [("E7", None, "Bar 1-2: 六弦空弦低音脉冲"), ("A7", "E7", "Bar 3-4: 五六弦根音呼应"), ("A7", None, "Bar 5-6: 四级属七滑入"), ("E7", None, "Bar 7-8: 稳定低音节奏")]),
            ("终结转换 B", [("B7", None, "Bar 9: 五级 B7 明亮收紧"), ("A7", None, "Bar 10: 下行释放色彩"), ("E7", "A7", "Bar 11: 对称分解呼应"), ("E7", "B7", "Bar 12: 属七领起循环")]),
        ],
        [(6, 0), (5, 2), (4, 0), (3, 1), (5, 0), (3, 0), (2, 2), (5, 2)], True
    ),
    (
        "pd_exp_red_river_waltz", "田纳西月夜华尔兹 (3/4分解)", "传统民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "C", "C", 0, 96, "3/4", 2,
        ["3/4华尔兹", "C/F/G7", "抒情摇摆"],
        "3/4 拍『根音-高音-高音』三拍圆舞曲摆动感，F 可用免横按或小横按",
        [
            ("华尔兹主歌 A", [("C", None, "1拍厚重根音 2-3拍轻点"), ("C", None, "保持三拍匀称呼吸"), ("F", None, "四级过渡注意低音干净"), ("C", None, "回稳三弦空弦")]),
            ("圆舞曲副歌 B", [("G7", None, "属七推进情绪起伏"), ("C", None, "舒展三连音摇曳感"), ("F", "G7", "四五级流畅过渡"), ("C", None, "温柔圆舞收束")]),
        ],
        [(5, 3), (2, 1), (1, 0), (4, 3), (3, 2), (1, 1), (6, 3), (1, 0)], True
    ),
    (
        "pd_exp_my_bonnie_34", "邦妮跨过海洋 My Bonnie", "苏格兰传统民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 108, "3/4", 2,
        ["3/4民谣", "G/C/D7", "海风摇摆"],
        "苏格兰 3/4 经典民歌，六度大跳主旋律配合宽广 G-C-D7 伴奏",
        [
            ("海风主歌 A", [("G", None, "My Bonnie lies over ocean"), ("C", "G", "Over the rolling sea"), ("C", "G", "Look out to the horizon"), ("A7", "D7", "Bring Bonnie back home")]),
            ("齐唱副歌 B", [("G", None, "Bring back oh bring back"), ("C", None, "Bring back my Bonnie"), ("G", "D7", "Across the misty waves"), ("D7", "G", "To me forevermore")]),
        ],
        [(4, 0), (2, 0), (2, 1), (2, 0), (3, 2), (3, 0), (4, 2), (4, 0)], True
    ),
    (
        "pd_exp_danny_boy_ballad", "伦敦德里小调 / 丹尼男孩", "爱尔兰传统民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "C", "C", 0, 72, "4/4", 2,
        ["爱尔兰民谣", "转位低音", "指弹弹唱"],
        "配合 C/E 与 G/B 顺滑低音线条，呈现爱尔兰牧歌式悠远纵深感",
        [
            ("牧歌前段 A", [("C", "C/E", "Oh Danny boy the pipes"), ("Fmaj7", "Fm" if False else "Dm", "The pipes are calling"), ("C", "Am", "From glen to glen and"), ("Dm", "G7", "down the mountain side")]),
            ("深情高潮 B", [("C", "C/E", "The summers gone and"), ("Fmaj7", "G", "all the roses falling"), ("C", "G/B", "Tis you must go"), ("Am", "G", "and I must bide")]),
        ],
        [(2, 0), (2, 1), (2, 3), (1, 0), (2, 3), (2, 1), (3, 2), (2, 1)], True
    ),
    (
        "pd_exp_shenandoah", "谢南多亚河 Shenandoah", "美国传统河工民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "D", "D", 0, 74, "4/4", 2,
        ["D调大调", "宽广长音", "D/Bm7/G"],
        "慢速 74 BPM，用丰富延音串联 D → Bm7 → G → A 的辽阔画面感",
        [
            ("河畔主歌 A", [("D", None, "Oh Shenandoah I long"), ("G", "D", "to hear your waters roll"), ("Bm7", "G", "Away you rolling river"), ("D", "A", "Across the wide valley")]),
            ("副歌回望 B", [("D", "F#m7", "Seven long years I"), ("G", "Em7", "walked the wide prairie"), ("D", "A", "Away we are bound away"), ("G", "D", "Across the wide river")]),
        ],
        [(4, 0), (3, 2), (2, 3), (1, 2), (1, 5), (1, 3), (1, 2), (2, 3)], True
    ),
    (
        "pd_exp_whiskey_jar_folk", "罐中威士忌 Folk 律动版", "爱尔兰传统民谣 (公版)", "欧美经典",
        "guitar", "guitar_standard", "G", "G", 0, 118, "4/4", 2,
        ["凯尔特民谣", "切音推进", "G/Em/C/D"],
        "标志性爱尔兰四和弦叙事 G → Em → C → D，副歌全扫劲道十足",
        [
            ("叙事主歌 A", [("G", None, "As I was walking over"), ("Em", None, "Cork and Kerry mountains"), ("C", None, "I met with Captain Farrell"), ("G", "D", "Money he was counting")]),
            ("爽朗副歌 B", [("G", None, "Musha ring dum-a-do"), ("D", None, "Whack fol the daddy-o"), ("C", "G", "Raise the chorus loud"), ("C", "D", "Back to G refrain")]),
        ],
        [(3, 0), (2, 0), (1, 0), (1, 2), (1, 3), (1, 2), (1, 0), (2, 3)], True
    ),
    (
        "pd_exp_drunken_sailor_68", "醉酒水手 6/8 航行变奏", "传统航海号子 (公版)", "欧美经典",
        "guitar", "guitar_standard", "Am", "Am", 0, 122, "6/8", 2,
        ["6/8强律动", "Am-G两和弦", "民谣扫弦"],
        "6/8 拍强劲出海推进感，仅靠 Am 与 G 两和弦交替即可演出强大气场",
        [
            ("水手号子 A", [("Am", None, "What shall we do with"), ("G", None, "the drunken sailor"), ("Am", None, "Early in the morning"), ("G", "Am", "Lift him up the mast")]),
            ("合唱高潮 B", [("Am", None, "Way hay and up she rises"), ("G", None, "Steady on the 6/8 beat"), ("Am", None, "Drive the downbeat strong"), ("G", "Am", "Settle on the deck")]),
        ],
        [(3, 2), (3, 2), (3, 2), (3, 0), (4, 2), (3, 0), (3, 2), (5, 0)], True
    ),
    (
        "pd_exp_londonderry_68", "海湾微风 6/8 分解练习曲", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "Em", "Em", 0, 108, "6/8", 2,
        ["6/8分解", "Em/C/G/D", "左手指法"],
        "标准的 6/8 拍 p-i-m-a-m-i 分解练习，巩固 Em → C → G → D 流动感",
        [
            ("6/8分解 A", [("Em", None, "1-2-3 4-5-6 匀称波浪"), ("C", None, "五弦根音带高音二弦"), ("G", None, "六弦三品稳健跨度"), ("D", None, "清亮属音收止半句")]),
            ("情绪推进 B", [("Em", None, "轻微加重第一拍与第四拍"), ("C", "G", "三拍转和弦练习"), ("Am", "B7", "小调张力抬升"), ("Em", None, "自然余韵结束")]),
        ],
        [(6, 0), (4, 2), (3, 0), (1, 0), (2, 0), (3, 0), (5, 3), (2, 1)], True
    ),
    (
        "pd_exp_jasmine_dropd", "采茶谣 / Drop D 东方五声练习", "浙江民间小调 (公版主题)", "经典金曲",
        "guitar", "guitar_drop_d", "D", "D", 0, 88, "4/4", 2,
        ["Drop D定弦", "东方五声音阶", "免横按"],
        "6 弦降至 D2，以空弦深沉低音衬托明亮五声音阶指弹旋律",
        [
            ("五声引子 A", [("D", None, "六弦空弦D2饱满共振"), ("G", None, "高音一弦五声音阶流动"), ("D", "A7", "灵动跳进回归"), ("D", None, "留白泛音点缀")]),
            ("副歌欢快 B", [("G", None, "明快切分点缀茶园图景"), ("D", None, "低音弦稳定行进"), ("Em7", "A7", "轻盈过渡句尾"), ("D", None, "Drop D 浑厚收尾")]),
        ],
        [(6, 0), (3, 2), (2, 3), (1, 0), (1, 2), (1, 0), (2, 3), (3, 2)], True
    ),
    (
        "pd_exp_country_walk_slash", "阶梯低音散步曲 (C-G/B-Am-Am/G)", "Daishu Original Drill", "经典金曲",
        "guitar", "guitar_standard", "C", "C", 0, 78, "4/4", 2,
        ["转位低音", "Bass线下行", "民谣弹唱"],
        "训练 C → G/B → Am → Am/G → Fmaj7 的经典下行低音线连接",
        [
            ("下行低音 A", [("C", "G/B", "五弦3品下行至五弦2品"), ("Am", "Am/G", "五弦空弦接六弦3品"), ("Fmaj7", "C/E", "四级接三级转位"), ("Dm", "G7", "二级接五级属七")]),
            ("圆满展开 B", [("C", "G/B", "左手平滑下行不中断"), ("Am", "G", "低音清晰有歌唱性"), ("Fmaj7", "G", "饱满副歌抬升"), ("C", None, "稳稳落回根音 C")]),
        ],
        [(5, 3), (5, 2), (5, 0), (6, 3), (4, 3), (6, 0), (4, 0), (6, 3)], True
    ),
    (
        "pd_exp_fengyang_drum", "凤阳花鼓 (东方大调切音)", "安徽传统民歌 (公版)", "经典金曲",
        "guitar", "guitar_standard", "G", "G", 0, 100, "4/4", 2,
        ["中国民歌", "五声音阶", "交替律动"],
        "中国经典民歌 G 调编配，前奏三连感花鼓节奏生动有趣",
        [
            ("花鼓主歌 A", [("G", None, "左手不慌右手轻扫"), ("D", "G", "左手一打鼓来右手拿锣"), ("Em", "D", "得儿隆冬飘一飘"), ("G", None, "一飘一飘花鼓声")]),
            ("欢庆段落 B", [("C", "G", "明快大调对比"), ("Am", "D", "欢腾跳跃乐句"), ("G", "D", "收紧切音力度"), ("G", None, "明朗定音")]),
        ],
        [(2, 0), (1, 3), (1, 5), (1, 3), (1, 0), (2, 3), (2, 0), (3, 0)], True
    ),

    # ==================== C. 古典尼龙指弹（8 首，自动路由 classical_solo） ====================
    (
        "pd_exp_bach_minuet_g", "巴赫 G大调小步舞曲 BWV Anh.114", "J.S. Bach / Petzold (公版)", "古典指弹",
        "guitar", "guitar_standard", "G", "G", 0, 108, "3/4", 2,
        ["巴洛克古典", "3/4复调", "尼龙独奏"],
        "尼龙弦古典独奏指弹，高音声部与低音线条清晰对位",
        [
            ("主题呈现 A", [("G", None, "高音一弦清晰唱出舞曲主题"), ("C", "G", "四级短暂点缀后回G"), ("D7", "G", "三拍优雅平衡推进"), ("C", "D", "属向半终止准备重复")]),
            ("对位发展 B", [("Em", None, "转入关系小调展开对话"), ("Bm", "Em", "指尖控制细腻力度对比"), ("Am", "D7", "阶梯式平稳下沉"), ("G", None, "典雅巴洛克收束")]),
        ],
        [(1, 3), (3, 0), (2, 0), (2, 1), (2, 3), (1, 3), (3, 0), (3, 0)], True
    ),
    (
        "pd_exp_carulli_andante", "卡路里 C大调行板练习曲", "Ferdinando Carulli (1770-1841, 公版)", "古典指弹",
        "guitar", "guitar_standard", "C", "C", 0, 88, "4/4", 2,
        ["古典入门", "分解琶音", "尼龙独奏"],
        "尼龙弦 p-i-m-a 古典分解经典，锻炼右手指肉与指甲轮流触弦",
        [
            ("古典分解 A", [("C", None, "拇指稳住五弦低音延音"), ("G7", None, "三指一指清晰交替"), ("C", "F", "温和四级扩展和声"), ("C", "G7", "优雅句读呼吸")]),
            ("行板再现 B", [("Am", None, "短暂转向小调柔和色彩"), ("Dm", "G7", "二五级经典解决"), ("C", "G7", "逐步放轻收尾"), ("C", None, "清澈自然共鸣结束")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (4, 0), (3, 0), (2, 0), (1, 1)], True
    ),
    (
        "pd_exp_sor_study_op60", "索尔练习曲 Op.60 No.1", "Fernando Sor (1778-1839, 公版)", "古典指弹",
        "guitar", "guitar_standard", "C", "C", 0, 92, "4/4", 2,
        ["古典必学", "旋律声部", "尼龙独奏"],
        "尼龙弦古典练习典范，突出二弦与一弦如歌般的指弹旋律线条",
        [
            ("歌唱段 A", [("C", None, "四分音符清晰旋律推进"), ("G", "C", "低音衬托不抢声部"), ("F", "Dm", "柔和次中音和弦过渡"), ("G7", None, "从容停留在属和弦")]),
            ("华彩段 B", [("C", "E7", "离调属七带来惊喜明暗"), ("Am", "F", "深沉小调承接"), ("C", "G7", "收拢力度回归纯洁"), ("C", None, "古雅休止收尾")]),
        ],
        [(5, 3), (2, 1), (1, 0), (2, 3), (1, 1), (1, 0), (2, 3), (2, 1)], True
    ),
    (
        "pd_exp_giuliani_arpeggio", "朱利亚尼右手琶音练习曲 Op.1", "Mauro Giuliani (1781-1829, 公版)", "古典指弹",
        "guitar", "guitar_standard", "C", "C", 0, 96, "4/4", 2,
        ["右手120首基础", "琶音控制", "尼龙独奏"],
        "尼龙弦古典右手经典训练，C 与 G7 纯净和声中打磨均匀颗粒感",
        [
            ("琶音循环 A", [("C", None, "p-i-m-a-m-i 颗颗饱满"), ("G7", None, "五指落四弦五弦交替"), ("C", None, "控制高音一弦音色明亮"), ("G7", "C", "快速精准归位")]),
            ("和声扩展 B", [("F", "C", "四一级交替拓展指幅"), ("Dm", "G7", "二级到五级圆润连贯"), ("C", "G7", "稳定匀速收紧"), ("C", None, "完整五弦琶音结束")]),
        ],
        [(5, 3), (3, 0), (2, 1), (1, 0), (2, 1), (3, 0), (4, 0), (1, 1)], True
    ),
    (
        "pd_exp_tarrega_lagrima", "泪 Lagrima (前奏曲)", "Francisco Tarrega (1852-1909, 公版)", "古典指弹",
        "guitar", "guitar_standard", "E", "E", 0, 72, "3/4", 3,
        ["泰雷加经典", "尼龙浪漫派", "3/4古典"],
        "泰雷加尼龙弦诗意名曲，3/4 拍中融入高把位滑音与柔美叹息句",
        [
            ("悲歌主题 A", [("E", None, "高音一弦滑奏如泣如诉"), ("B7", None, "保持六弦开放隐约余韵"), ("A", "B7", "柔和四五级呼应"), ("E", None, "轻叹式回归主音")]),
            ("小调中段 B", [("C#m", None, "四品横按展开内敛感伤"), ("F#m7", "B7", "委婉过渡回主调"), ("A", "B7", "三拍抒情推高再回落"), ("E", None, "泛音般透明收尾")]),
        ],
        [(1, 4), (1, 5), (1, 7), (1, 4), (1, 2), (1, 4), (1, 2), (1, 0)], True
    ),
    (
        "pd_exp_spanish_folia", "西班牙福利亚舞曲主题 La Folia", "传统古典主题 (公版)", "古典指弹",
        "guitar", "guitar_standard", "Dm", "Dm", 0, 84, "3/4", 2,
        ["早期古典", "3/4庄严舞曲", "尼龙独奏"],
        "尼龙弦演绎 17 世纪欧洲最具代表性的小调三拍进行 Dm-A-Dm-C-F-C-Dm-A",
        [
            ("庄严呈示 A", [("Dm", None, "四弦空弦引出古老旋律"), ("A7", None, "和声小调五级导音"), ("Dm", None, "沉稳落地小调主和弦"), ("C", None, "转入明亮平行大调属音")]),
            ("舞曲收束 B", [("F", None, "平行大调灿烂展现"), ("C", None, "回稳过渡和弦"), ("Dm", "A7", "紧密三拍张力"), ("Dm", None, "庄重三弦延音收尾")]),
        ],
        [(4, 0), (2, 3), (1, 0), (1, 1), (1, 0), (2, 3), (2, 2), (2, 3)], True
    ),
    (
        "pd_exp_paganini_romance_e", "帕格尼尼吉他浪漫曲主题", "Niccolo Paganini (1782-1840, 公版)", "古典指弹",
        "guitar", "guitar_standard", "Am", "Am", 0, 76, "4/4", 3,
        ["帕格尼尼", "浪漫派古典", "尼龙独奏"],
        "尼龙弦歌唱性独奏，突出靠弦弹法般的温暖中音与柔美倚音",
        [
            ("歌谣主段 A", [("Am", None, "温暖指肉内声部托底"), ("E7", None, "指甲靠弦亮出主导音"), ("Am", "Dm", "深情小调扩展线条"), ("Am", "E7", "戏剧化留白")]),
            ("浪漫发展 B", [("C", "G", "短暂明亮大调曙光"), ("F", "E7", "拿波里式温暖过渡"), ("Dm", "E7", "深沉叹息回落"), ("Am", None, "诗意渐弱消散")]),
        ],
        [(2, 1), (1, 0), (1, 1), (1, 0), (2, 3), (2, 1), (3, 2), (3, 1)], True
    ),
    (
        "pd_exp_brahms_lullaby_nylon", "勃拉姆斯摇篮曲 (古典尼龙改编)", "Johannes Brahms (1868, 公版)", "古典指弹",
        "guitar", "guitar_standard", "C", "C", 0, 72, "3/4", 2,
        ["古典摇篮曲", "3/4抒情", "尼龙独奏"],
        "尼龙弦柔美三拍摇篮曲，用轻柔大拇指与指尖描绘宁静夜色",
        [
            ("温柔摇篮 A", [("C", None, "Lullaby and goodnight"), ("G7", None, "With roses bedight"), ("G7", None, "Soft night breeze"), ("C", None, "Sleep safely till morn")]),
            ("梦境副歌 B", [("F", "C", "May thy slumbers be deep"), ("G7", "C", "Angels watch while you sleep"), ("F", "G7", "Dim lights fade gently"), ("C", None, "Dream sweet in the night")]),
        ],
        [(2, 1), (2, 1), (1, 0), (2, 1), (2, 1), (1, 0), (2, 1), (1, 3)], True
    ),

    # ==================== D. 尤克里里专区（6 首，instrument="ukulele", tuning_id="ukulele_standard"） ====================
    (
        "pd_exp_uku_row_boat", "划船歌 Row Row Row Your Boat (尤克里里)", "传统童谣 (公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 100, "4/4", 1,
        ["一指C和弦", "尤克里里启蒙", "欢快弹唱"],
        "90% 段落都在一指 C 和弦上完成，仅句尾切换一次 G 即可完整弹唱",
        [
            ("启蒙划桨 A", [("C", None, "Row row row your boat"), ("C", None, "Gently down the stream"), ("C", None, "Merrily merrily merrily"), ("G", "C", "Life is but a dream")]),
            ("轻快轮唱 B", [("C", None, "一指轻松稳住节奏"), ("F", "C", "加练两指 F 和弦"), ("G", None, "换把点缀属和弦"), ("C", None, "清脆收尾")]),
        ],
        [(3, 0), (3, 0), (3, 0), (2, 0), (1, 0), (2, 0), (1, 0), (1, 3)], True
    ),
    (
        "pd_exp_uku_happy_birthday", "生日快乐歌 Happy Birthday (尤克里里)", "传统民谣 (1893 主题, 公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 96, "3/4", 1,
        ["派对必弹", "3/4三拍", "尤克里里"],
        "聚会万能必练！3/4 拍使用 C / G / F 三个尤克里里基础开放和弦",
        [
            ("祝福前半句 A", [("C", None, "Happy birthday to you"), ("G", None, "Keep steady 3/4 beat"), ("G", None, "Happy birthday to you"), ("C", None, "Return home to C")]),
            ("祝福高潮 B", [("C", None, "Raise the joyful song"), ("F", None, "Bright two-finger F"), ("C", "G", "Lead cleanly into final bar"), ("C", None, "Big cheerful strum")]),
        ],
        [(3, 0), (3, 0), (3, 2), (3, 0), (2, 1), (2, 0), (3, 0), (3, 2)], True
    ),
    (
        "pd_exp_uku_ode_to_joy", "欢乐颂四弦琴版 (尤克里里)", "Beethoven (公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 102, "4/4", 1,
        ["贝多芬经典", "尤克里里指弹", "C/G/F"],
        "用高音四弦 High-G 清亮音色演绎贝多芬欢乐颂主题",
        [
            ("主题呈现 A", [("C", None, "二弦空弦开启经典旋律"), ("G", None, "明亮下扫过渡"), ("C", "F", "流畅并指换把"), ("C", "G", "半终止清晰停顿")]),
            ("辉煌合奏 B", [("G", "C", "四连拍推进副歌"), ("F", "G", "欢快跳跃四弦扫弦"), ("C", "G", "高音一弦明亮呼应"), ("C", None, "饱满主和弦结束")]),
        ],
        [(2, 0), (2, 0), (2, 1), (1, 0), (1, 0), (2, 1), (2, 0), (3, 2)], True
    ),
    (
        "pd_exp_uku_jingle_bells", "铃儿响叮当 Jingle Bells (尤克里里)", "James Pierpont (1857, 公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 118, "4/4", 1,
        ["节日欢快", "尤克里里扫弦", "C/F/G"],
        "1857 年公版圣诞经典，尤克里里明亮切音扫弦带来清脆铃铛感",
        [
            ("雪橇前段 A", [("C", None, "Dashing through the snow"), ("F", None, "In a one horse open sleigh"), ("G", None, "Over the fields we go"), ("C", None, "Laughing all the way")]),
            ("铃铛副歌 B", [("C", None, "Jingle bells jingle bells"), ("F", "C", "Jingle all the way"), ("F", "C", "Oh what fun it is"), ("G", "C", "In a one horse open sleigh")]),
        ],
        [(2, 0), (2, 0), (2, 0), (2, 0), (1, 3), (3, 0), (3, 2), (2, 0)], True
    ),
    (
        "pd_exp_uku_oh_susanna", "噢苏珊娜尤克里里版", "Stephen Foster (1848, 公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 112, "4/4", 1,
        ["乡村弹唱", "尤克里里", "三和弦"],
        "尤克里里 C / F / G 轻快乡村扫弦，配合三二弦旋律前奏极易上手",
        [
            ("轻快主歌 A", [("C", None, "Sunny four-string groove"), ("G", None, "Clean triangle transition"), ("C", None, "Bounce gently on 2 and 4"), ("G", "C", "Land back on bright C")]),
            ("欢笑副歌 B", [("F", None, "Bright two-finger lift"), ("C", "G", "Crisp down-up strumming"), ("C", None, "Hold high-G shimmer"), ("G", "C", "Cheerful cadence finish")]),
        ],
        [(3, 0), (3, 2), (2, 0), (1, 0), (1, 3), (1, 3), (1, 3), (1, 0)], True
    ),
    (
        "pd_exp_uku_aloha_oe", "夏威夷珍重 Aloha Oe (尤克里里)", "Queen Lili'uokalani (1878, 公版)", "尤克里里专区",
        "ukulele", "ukulele_standard", "C", "C", 0, 76, "4/4", 2,
        ["夏威夷经典", "抒情分解", "尤克里里"],
        "1878 年夏威夷公版国宝名曲，慢速细腻分解凸显四弦琴岛屿温暖余韵",
        [
            ("海岛抒情 A", [("C", None, "Proudly sweeps the rain"), ("F", "C", "On down the green cliff"), ("G", None, "Gentle island sway"), ("C", None, "Soft four-string sustain")]),
            ("珍重副歌 B", [("F", None, "Aloha oe farewell to thee"), ("C", None, "Warm open C resonance"), ("G", "C", "Until we meet again"), ("F", "C", "Peaceful ocean sunset")]),
        ],
        [(2, 0), (2, 1), (2, 3), (1, 0), (1, 3), (1, 0), (2, 1), (2, 0)], True
    ),
]
