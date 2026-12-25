/**
 * 榫卯打螺丝 Screw & Mortise Jam - 中/英双语本地化模块 (i18n.js)
 * 零外部依赖 UMD 模块，同时支持 Web 浏览器与 Android 双渠道壳。
 */
(function (global) {
  'use strict';

  var STORAGE_KEY = 'im9_04_lang';

  var EN_CHAPTER_TITLES = [
    'First Mortise', 'Chain Unbind', 'Craft Apprentice', 'Layered Puzzle', 'Crucial Pin',
    'Yin-Yang Lock', 'Nine-Palace Core', 'Exquisite Split', 'Artisan Manual', 'Building Canon',
    'Dou-Gong Eaves', 'Hidden Dovetail', 'Soaring Roof', 'Golden Pillars', 'Caisson Dome',
    'Rosewood Maze', 'Nanmu Craft', 'Myriad Joints', 'Grandmaster Trial', 'One With Wood'
  ];

  var EN_LEVEL_MOTIFS = [
    'Dovetail Lock', 'Twin Beams', 'Tiered Brackets', 'Column Frame', 'Mitre Break',
    'Sliding Key', 'Four-Way Bite', 'Hanging Beam', 'Caisson Loop', 'Bowtie Splice',
    'Bracket Brace', 'Eave Leverage', 'Clasp Tenon', 'King-Post Core', 'Ice-Crack Grid',
    'Twin-Cheek Gate', 'Inward Cant', 'Lattice Clouds', 'Corner Beam', 'Pure Mortise'
  ];

  var EN_COLORS = ['Crimson', 'Cobalt', 'Jade', 'Amber', 'Violet', 'Cyan', 'Rose'];
  var ZH_COLORS = ['朱砂红', '景泰蓝', '翡翠绿', '琥珀金', '紫檀紫', '天青色', '胭脂粉'];

  var EN_KNOWLEDGE_CARDS = [
    { id: 0, title: 'Dovetail Tenon', era: 'Neolithic Hemudu Lineage', category: 'Classic Joint', summary: 'A trapezoidal wedge-shaped tenon locks tighter under tension, anchoring timber frames.' },
    { id: 1, title: 'Dougong Brackets', era: 'Western Zhou–Qing', category: 'Eave Load', summary: 'Interlocking blocks and bracket arms disperse roof weight onto columns while absorbing quakes.' },
    { id: 2, title: 'Bluestone Xumi Base', era: 'Northern–Qing', category: 'Foundation', summary: 'Waisted carved stone plinths elevate timber above damp ground and stabilize the hall.' },
    { id: 3, title: 'Xieshan Hip-Gable', era: 'Han–Tang Peak', category: 'Roof Style', summary: 'Blends hipped and gabled silhouettes with upturned ridges for stately yet airy grace.' },
    { id: 4, title: 'Yingxian Timber Pagoda', era: 'Liao Dynasty (1056)', category: 'Wood Wonder', summary: 'Built without a single iron nail using over fifty Dougong forms, standing near a millennium.' },
    { id: 5, title: 'Chuandou Frame', era: 'Southern Vernacular', category: 'Frame System', summary: 'Slender posts tied by penetrating tie-beams resist wind and tremor with airy lightness.' },
    { id: 6, title: 'Tailiang Post-Beam', era: 'Northern Palaces', category: 'Frame System', summary: 'Stacked beams and dwarf posts span wide, column-free ceremonial halls.' },
    { id: 7, title: 'Wedged Scarf Joint', era: 'Ming Timber & Furniture', category: 'Extension Joint', summary: 'Two curved members scarf together and lock in four directions with a square hardwood peg.' },
    { id: 8, title: 'Zongjiao Corner', era: 'Song–Ming Craft', category: '3-Way Corner', summary: 'Three square rails meet at a corner in three mitered planes that read as one solid cube.' },
    { id: 9, title: 'Gejian Shoulder', era: 'Traditional Sash', category: 'Frame Corner', summary: 'Beveled shoulder cheeks hide end-grain seams while boosting corner torsional stiffness.' },
    { id: 10, title: 'Zouma Sliding Pin', era: 'Demountable Wood', category: 'Hidden Lock', summary: 'A tapered concealed peg slides along a slot to lock tight and reverses cleanly to disassemble.' },
    { id: 11, title: 'Zaojing Caisson', era: 'Han–Tang Onward', category: 'Ceiling Vault', summary: 'Stepped square coffers rise into an acoustic cupola symbolizing water to guard against fire.' },
    { id: 12, title: 'Flying Upturned Eaves', era: 'Tang–Song Mature', category: 'Eave Craft', summary: 'Cantilevered corner rafters curve skyward for daylight, rain drainage, and buoyant silhouette.' },
    { id: 13, title: 'Queti Knee Brace', era: 'Northern Wei–Qing', category: 'Corner Brace', summary: 'Carved short brackets tucked in column-beam corners shorten clear spans and curb shear.' },
    { id: 14, title: 'Golden Nanmu Wood', era: 'Imperial Timber', category: 'Fine Wood', summary: 'Dense, fragrant, and rot-resistant timber famed for shimmering golden fiber chatoyancy.' },
    { id: 15, title: 'Overlord Fist Beam', era: 'Song–Qing Halls', category: 'Cantilever', summary: 'Heavy tie-beam tips project past corner columns to balance overhanging roof moments.' },
    { id: 16, title: 'Stone Column Plinth', era: 'Shang–Qing', category: 'Moisture Seal', summary: 'Stone bases block ground damp; columns rest flat atop them so seismic energy dissipates by slip.' },
    { id: 17, title: 'Dule Guanyin Pavilion', era: 'Liao (984 AD)', category: 'Wood Wonder', summary: 'Survived over twenty major earthquakes thanks to thousands of semi-rigid mortise nodes.' },
    { id: 18, title: 'Cross Halving Joint', era: 'Lattice & Framing', category: 'Planar Cross', summary: 'Matching half-lap notches interlock flush so crossing bars brace one another equally.' },
    { id: 19, title: 'Chajian Shoulder', era: 'Classic Tables', category: 'Load Node', summary: 'Slotted legs grip beveled apron shoulders—gravity only pulls the joint tighter.' },
    { id: 20, title: 'Baojian Mitered Waist', era: 'Tall Stands', category: 'Flush Corner', summary: 'Concealed right-angle tenons hide below the waist molding with zero exposed end grain.' },
    { id: 21, title: 'Through vs Blind Tenon', era: 'Joinery Taxonomy', category: 'Joint Types', summary: 'Through tenons show proud end grain for strength; blind tenons stop inside for clean faces.' },
    { id: 22, title: 'Bowtie Butterfly Key', era: 'Panel Splice', category: 'Crack Arrest', summary: 'Double-dovetail inlays bridge plank seams to keep wide boards from splitting as wood dries.' },
    { id: 23, title: 'Chaoshou Folded Lock', era: 'Yingzao Fashi (1103)', category: 'Angle Lock', summary: 'Bevel-cut twin battens clasp like folded hands for crisp alignment and shear resistance.' },
    { id: 24, title: 'Mantis-Head Hook', era: 'Balustrades', category: 'Hook Tenon', summary: 'A hooked tenon drops into its mortise and seats downward so rails cannot pull free.' },
    { id: 25, title: 'Cejiao & Shengqi', era: 'Yingzao Fashi', category: 'Optical Statics', summary: 'Outer posts lean subtly inward while corner posts rise slightly, giving halls rock-solid poise.' },
    { id: 26, title: 'Coffered Grid Ceiling', era: 'Song–Qing Halls', category: 'Ceiling Grid', summary: 'Painted wood panels sit inside timber coffers to screen rough rafters and hold warmth.' },
    { id: 27, title: 'Chiwen Ridge Finial', era: 'Han–Tang Evolution', category: 'Roof Seal', summary: 'Crowning finials cap ridge timber joints against rain while completing the skyline.' },
    { id: 28, title: 'Seasonal Expansion Gap', era: 'Bench Wisdom', category: 'Wood Movement', summary: 'Planks shrink across the grain; master joiners leave breathing room inside every mortise.' },
    { id: 29, title: 'Xuanzi Polychrome', era: 'Yuan–Qing', category: 'Beam Finish', summary: 'Mineral-pigment spiral motifs seal architraves against sun checking and wood-boring pests.' },
    { id: 30, title: 'One-Dou Three-Sheng', era: 'Tang–Song Cluster', category: 'Simple Bracket', summary: 'A single bearing block carries three upper cushions—signature of garden pavilions.' },
    { id: 31, title: 'Ang Cantilever Arm', era: 'Double-Eave Halls', category: 'Lever Arm', summary: 'Slanted lever arms pass through brackets, using inner roof weight to lift outer eaves.' },
    { id: 32, title: 'King Post & Camel Hump', era: 'Tailiang Nodes', category: 'Load Cushion', summary: 'Stubby king posts over curved camel blocks pass ridge loads gently into lower beams.' },
    { id: 33, title: 'Glazed Barrel Tiles', era: 'Northern Wei–Qing', category: 'Waterproof Roof', summary: 'Concave pan tiles capped by convex barrel tiles channel downpours cleanly off the roof.' },
    { id: 34, title: 'Ice-Crack Lattice', era: 'Jiangnan Gardens', category: 'Fretwork', summary: 'Short beveled sticks lock into a fractured-ice mosaic that forms a rigid closed ring.' },
    { id: 35, title: 'Twin-Cheek Tenon', era: 'Heavy Carpentry', category: 'High-Torque', summary: 'Paired cheek tenons straddle the post shoulders, doubling bending strength over a single tongue.' },
    { id: 36, title: 'Luban Carpenter Rule', era: 'Spring-Autumn Lore', category: 'Modular Scale', summary: 'Auspicious eight-inch divisions encode modular timber proportions and human ergonomics.' },
    { id: 37, title: 'Tiangong Kaiwu: Joinery', era: 'Ming (1637)', category: 'Treatise', summary: 'Without glue, traditional joinery relies on grain orientation and wedge friction to endure.' },
    { id: 38, title: 'Sky-Piercing Arch Pillars', era: 'Ming–Qing Gates', category: 'Monument', summary: 'Towering stone-clamped gateposts resist typhoons through deep blind mortises and drum stones.' },
    { id: 39, title: 'Crescent Lotus Pond', era: 'Academy Gardens', category: 'Microclimate', summary: 'A courtyard pond tempers humidity for woodwork while mirroring upturned eaves in still water.' }
  ];

  var COURTYARD_STAGES = {
    zh: [
      { stage: 1, shortName: '须弥座', name: '1. 青石须弥座地基', buffText: '永久增益：每关开局额外奖励赏银 +30 🪙', summaryTag: '开局+30赏银' },
      { stage: 2, shortName: '楠木柱', name: '2. 楠木金柱立架', buffText: '永久增益：连消封箱得分加成 +30% 🔥', summaryTag: '连击得分+30%' },
      { stage: 3, shortName: '重昂拱', name: '3. 七踩重昂斗拱', buffText: '永久增益：每日免费鲁班神锤次数 +1 🔨', summaryTag: '每日神锤×1' },
      { stage: 4, shortName: '歇山檐', name: '4. 琉璃歇山飞檐', buffText: '永久增益：拆钉与通关金丝楠木掉落 +40% 🪵', summaryTag: '楠木产量+40%' },
      { stage: 5, shortName: '鎏金匾', name: '5. 御笔鎏金牌匾', buffText: '永久增益：每日免费神锤升至 2 次 & 连击得分 +65% 🏮', summaryTag: '每日神锤×2' },
      { stage: 6, shortName: '锦鲤池', name: '6. 锦鲤荷花泮池', buffText: '宗师赐福：每关开局自带 6 备用孔 + 额外赏银 +60 👑', summaryTag: '开局自带6孔' }
    ],
    en: [
      { stage: 1, shortName: 'Plinth', name: '1. Bluestone Xumi Plinth', buffText: 'Permanent: +30 bonus Coins on level clear 🪙', summaryTag: '+30 Coins' },
      { stage: 2, shortName: 'Pillars', name: '2. Golden Nanmu Columns', buffText: 'Permanent: +30% Combo Box Seal Score 🔥', summaryTag: 'Combo +30%' },
      { stage: 3, shortName: 'Brackets', name: '3. Tiered Dougong Brackets', buffText: 'Permanent: +1 Free Daily Mallet Smash 🔨', summaryTag: '1 Free Mallet/day' },
      { stage: 4, shortName: 'Eaves', name: '4. Glazed Flying Eaves', buffText: 'Permanent: +40% Nanmu Timber drop rate 🪵', summaryTag: 'Timber +40%' },
      { stage: 5, shortName: 'Plaque', name: '5. Gilded Imperial Plaque', buffText: 'Permanent: 2 Free Daily Mallets & +65% Combo Score 🏮', summaryTag: '2 Mallets/day' },
      { stage: 6, shortName: 'Pond', name: '6. Koi Lotus Crescent Pond', buffText: 'Grandmaster Boon: Start every level with 6 Buffer Slots + 60 Coins 👑', summaryTag: '6 Start Slots' }
    ]
  };

  var NPC_NAMES = {
    en: {
      npc_luban_01: 'Master Moheng · Luban Lineage',
      npc_luban_02: 'Palace Joiner · Shen',
      npc_luban_03: 'Jiangnan Artisan · Su',
      npc_luban_04: 'Huizhou Tenon King · Zhou',
      npc_luban_05: 'Pagoda Keeper · Lin',
      npc_luban_06: 'Timber Steward · Lu Yu',
      npc_luban_07: 'East Gate Carpenter',
      npc_luban_08: 'Apprentice Ah-Mu'
    }
  };

  var FAKE_ADS = {
    zh: [
      { emoji: '🔨🪵🔩', headline: '《鲁班大师速成班》', slogan: '开局一把小木锤，千年榫卯全靠敲！连闯 99 关停不下来！' },
      { emoji: '🏯✨👑', headline: '《营造天工录》', slogan: '攒齐金丝楠木与秘传图纸，亲手点亮七踩斗拱与锦鲤泮池！' },
      { emoji: '🌲🏺🛠️', headline: '《皇家紫檀工坊》', slogan: '一滴传世核桃油，生锈螺丝一拧就出，解压爽感翻倍！' }
    ],
    en: [
      { emoji: '🔨🪵🔩', headline: 'Master Joiner Academy', slogan: 'One wooden mallet to crack ancient mortise locks — non-stop 99-stage thrill!' },
      { emoji: '🏯✨👑', headline: 'Pavilion Craft Chronicle', slogan: 'Collect Golden Nanmu & Blueprints to restore tiered Dougong eaves and Koi Pond!' },
      { emoji: '🌲🏺🛠️', headline: 'Royal Rosewood Workshop', slogan: 'Unscrew stubborn pins with crisp ASMR clacks and cascading rigid-body timber drops!' }
    ]
  };

  var STRINGS = {
    zh: {
      page_title: '榫卯打螺丝 · 鲁班古建营造司 Screw & Mortise Jam',
      sdk_app_name: '榫卯打螺丝 · 鲁班营造司',
      safe_brand: '鲁班营造司 · MORTISE & PAVILION',
      btn_levels: '选关',
      btn_levels_title: '关卡图谱',
      btn_help_title: '玩法说明',
      btn_sound_title: '音效开关',
      btn_restart_title: '重玩本关',
      btn_lang_title: 'Switch Language / 切换语言',
      btn_lang_label: 'EN',
      meta_res_title: '拆螺丝与通关掉落金丝楠木、秘传图纸与赏银',
      meta_courtyard: '古建工坊',
      meta_rank: '大师榜',
      meta_rank_title: '全服大师闯关云排行榜',
      hammer_banner: '神锤已就绪：点击任意挡路木板直接敲碎！',
      badge_ad_free: '免费',
      badge_max: '已满级',
      prop_expand_name: '扩充孔位',
      prop_expand_sub: '当前 {cur}/7 孔',
      prop_expand_sub_max: '已满 7/7 孔',
      prop_hammer_name: '鲁班神锤',
      prop_hammer_sub: '敲碎任意木板',
      prop_hammer_sub_free: '古建特权直敲',
      badge_free_hammer: '🎁 免广×{n}',
      prop_clear_name: '清空暂存',
      prop_clear_sub: '移至场外托盘',
      hud_level: '第 {lv} 关',
      hud_score: '{score}分',
      tier_super_hard: '💀 超难 · 奖×2',
      tier_hard: '🔥 困难 · 奖×1.5',
      tier_relief: '✨ 解压关',
      tier_label_tutorial: '新手教学',
      tier_label_relief: '解压放松',
      tier_label_normal: '榫卯正关',
      tier_label_hard: '困难关',
      tier_label_super_hard: '超难关',
      crisis_badge: '⚠️ 备用孔位已满',
      crisis_title: '备用孔已满 · 是否复活？',
      crisis_desc: '当前真实进度 {pct}%，场上剩余 {plates} 块木板（{screws} 颗螺丝）。',
      crisis_progress: '本关真实完成度 {pct}%',
      crisis_quota: '本关剩余复活：广告 {ad}/1 · 赏银 {coin}/1',
      crisis_btn_ad: '🎬 看广告复活（清空暂存）· 限1次',
      crisis_btn_coin: '🪙 花费 90 赏银复活（清空暂存）· 限1次',
      crisis_btn_coin_low: '🪙 需 90 赏银复活（当前 {coins}）· 余额不足',
      crisis_btn_abandon: '↻ 放弃复活并重开本关',
      crisis_fail_badge: '💥 挑战失败',
      crisis_fail_title: '复活次数已耗尽',
      crisis_fail_desc: '本关真实完成度 {pct}%，广告与赏银复活均已用完，请重新挑战本关！',
      crisis_btn_retry: '↻ 重新挑战本关',
      win_grand_title: '🏆 榫卯宗师 · {total}关大满贯！',
      win_title: '第 {lv} 关通过{tag}',
      win_tag_super_hard: ' · 💀 超难双倍奖',
      win_tag_hard: ' · 🔥 困难1.5倍奖',
      win_stats: '用时 {sec} 秒 · 拆解 {plates} 块榫板 · 总分 {score}',
      win_loot_title: '🏯 营造司首通战利品掉落',
      win_loot_title_mul: '🏯 首通战利品掉落（含难度加成 ×{mul}）',
      win_loot_title_practice: '🪵 已通关练习模式（无重复赏银/图纸，防刷机制）',
      win_loot_wood: '金丝楠木',
      win_loot_bp: '秘传图纸',
      win_loot_coins: '营造赏银',
      win_double_btn: '🎬 看视频双倍领取楠木与图纸 ×2',
      win_double_done: '✓ 已双倍入库！快去修缮古建',
      win_courtyard_up: '🏯 古建工坊可升级! (立即点亮 ●)',
      win_courtyard_go: '🏯 前往古建工坊 ({pct}%)',
      win_next_btn: '下一关（第 {lv} 关）▶',
      win_next_replay: '回顾第 1 关 ▶',
      win_levels_btn: '☰ 选关列表',
      cy_title: '鲁班古建营造司',
      cy_progress: '修缮进度 {pct}% ({stage}/6阶)',
      cy_buff_zero: '✨ 点亮第 1 阶须弥座即可永久获得：每关开局额外 +30 赏银！',
      cy_buff_active: '👑 已生效增益：{tags}',
      cy_tab_stage: '{stage}阶',
      cy_cost: '所需建材: 🪵{wood} · 📜{bp}',
      cy_badge_built: '✓ 已落成发光',
      cy_btn_all_built: '🏯 六阶天工古建已圆满落成！',
      cy_btn_built_next: '✓ 本阶已落成 · 请点选第 {next} 阶',
      cy_badge_ready: '🔨 建材齐备 · 可修缮',
      cy_badge_need: '⏳ 正在筹集建材',
      cy_btn_upgrade: '🔨 消耗 🪵{wood} 📜{bp} · 立即修缮点亮！',
      cy_btn_shortage: '还差 🪵{wood} · 📜{bp}（去闯关收集）',
      cy_badge_locked: '🔒 需先修缮前序部件',
      cy_btn_locked: '🔒 请先按工序修缮第 {next} 阶',
      cy_pack_btn: '🪙 花费 80 赏银采购建材包 (+16🪵 +1📜)',
      cy_pack_btn_low: '🪙 赏银满 80 可兑建材包 (当前 {coins})',
      rank_title: '大师闯关排行榜',
      rank_loading: '☁️ 正在拉取全服榜...',
      rank_online: '☁️ 全服实时云榜',
      rank_offline: '📴 离线本地榜',
      rank_nick_placeholder: '输入你的鲁班匠师名号',
      rank_save_btn: '保存上榜',
      rank_my_strip: '👤 {nick} · 当前全服第 #{rank} 名 · 闯至第 {lv} 关 · 古建 {stage}/6 阶',
      rank_stage_max: '🏯 六阶大宗师',
      rank_stage_n: '🏯 古建 {stage}/6 阶',
      rank_stage_0: '🪵 营造学徒',
      rank_tag_me: ' (我)',
      rank_tag_cloud: ' · 全服玩家',
      rank_score_lv: '第 {lv} 关',
      level_modal_title: '榫卯图谱 · {total}关',
      level_unlock_summary: '已解锁第 {unlocked} / {total} 关 · 通关逐关解锁（已修掉跳关漏洞）',
      level_page_range: '第 {start} – {end} 关',
      level_prev_page: '◀ 上一页',
      level_next_page: '下一页 ▶',
      level_playable: '可战',
      help_title: '🔩 30秒看懂怎么玩',
      help_s1_title: '点螺丝 → 装进顶部同色盒子',
      help_s1_desc: '看顶部大盒子是什么颜色，直接<strong>点击</strong>木板上同颜色的螺丝；装满 3 颗自动封箱，拆光所有木板就过关！',
      help_s2_title: '先拆上层板 · 单钉会摆动',
      help_s2_desc: '带虚线发暗的螺丝被上层木板压住了，点不了；先把上面的木板拆掉。木板只剩 1 颗钉时会像钟摆一样摆开！',
      help_s3_title: '中间 5 个圆孔是暂存区',
      help_s3_desc: '和当前盒子不同色的螺丝会先存进中间 5 个圆孔；轮到同色盒子时自动飞上去。注意：<strong>5 孔塞满就失败</strong>！',
      help_got_it: '明白了，马上开拆 ▶',
      ad_skip: '⏩ 跳过直接领奖',
      ad_tag: '模拟趣味激励视频 · 实时回传 BI 大盘',
      ad_cancel: '✕ 关闭并放弃本次道具',
      ad_countdown: '激励广告 · {sec}s 后自动发奖',
      ad_reward_prefix: '看完立得奖励：{name}',
      ad_reward_expand: '➕ 扩充 +1 备用孔位',
      ad_reward_hammer: '🔨 鲁班神锤（敲碎任意木板）',
      ad_reward_clear: '🧹 清空暂存（移至场外托盘）',
      ad_reward_crisis_clear: '🎬 复活继续（清空暂存，限1次）',
      ad_reward_double_loot: '🪵📜 通关楠木与图纸双倍入库',
      ad_reward_default: '鲁班秘宝',
      box_next: '下一盒 · {color}',
      box_more: '+{n}盒',
      box_final: '✨ 最后一盒！加油！',
      box_target: '目标盒：{color}',
      box_sealed: '✓ 已封箱!',
      buf_near_full: '⚠️ 备用孔仅剩 {left} 位！优先拧当前目标盒同色螺丝！',
      buf_tut: '中间 5 个圆孔是暂存区（塞满 5 颗会失败）',
      buf_normal: '备用孔 ({occ}/{cap}) · 每次拆钉与通关均掉落楠木修缮古建工坊',
      float_swing: '单钉摆动!',
      float_blocked: '被上层木板挡住，先拆上面的板！',
      float_combo: '连消×{combo} +{score}分 +🪵{wood}',
      float_sealed: '封箱 +{score}分 +🪵1',
      float_smash: '🔨 鲁班神锤击碎! +🪵3(暂存)',
      float_drop_bp: '+🪵{wood} +📜图纸(通关入库)',
      float_drop_wood: '+🪵{wood}',
      plaque_text: '天工开物',
      tut_tap_here: '👆 点这里',
      tut1_step1_main: '👆 点一下这颗【红螺丝】，装进上方红盒子！',
      tut1_step1_sub: '凑满 3 颗自动封箱 · 把所有木板拆光就过关',
      tut1_step2_main: '👆 继续点剩下的【红螺丝】，拆掉顶层木板！',
      tut1_step2_sub: '还差 {left} 颗红螺丝就能封箱',
      tut1_step3_main: '🎉 顶板掉了！点 3 颗【蓝螺丝】装进蓝盒子！',
      tut1_step3_sub: '上层板掉走后，原本压住的螺丝就会解锁',
      tut1_step4_main: '✨ 最后一步：点 3 颗【绿螺丝】拆光全部木板！',
      tut1_step4_sub: '凑满这盒即刻通关',
      tut2_step1_main: '👆 点这颗【红螺丝】，看木板单钉下垂摆动！',
      tut2_step1_sub: '木板只剩 1 颗钉时会自动摆开，露出下面螺丝',
      tut2_step2_main: '⏳ 观察单钉摆动！木板停稳后露出下方红螺丝',
      tut2_step2_sub: '摆动过程中先别急着点被扫过的区域',
      tut2_step3_main: '🎉 木板摆开了！快点露出来的这颗【红螺丝】！',
      tut2_step3_sub: '装满上方红盒子即可继续',
      tut2_step4_main: '✨ 跟着顶部目标盒颜色，把剩余木板拆光！',
      tut2_step4_sub: '只剩 1 颗钉的板会自动让开位置',
      tut3_step1_main: '👆 蓝螺丝被挡住了！先点【红螺丝】暂存到圆孔',
      tut3_step1_sub: '不同色螺丝会先放进中间 5 个圆孔，塞满 5 颗会失败',
      tut3_step2_main: '✨ 蓝盒凑满 3 颗后，圆孔里的红螺丝会自动飞上去！',
      tut3_step2_sub: '先点蓝螺丝给蓝盒子封箱',
      toast_locked: '🔒 请先通关第 {lv} 关解锁！',
      toast_locked_target: '🔒 请先通关第 {unlocked} 关解锁第 {target} 关！',
      toast_hammer_pick: '🔨 请直接点击场上要敲碎的木板！',
      toast_expand_max: '本关备用孔位已扩至上限（7孔）！',
      toast_hammer_max: '🔨 本关鲁班神锤使用次数已达上限（2次）！',
      toast_hammer_ready: '🔨 神锤已处于就绪态，请点击场上木板！',
      toast_hammer_empty: '场上已无木板可敲碎！',
      toast_hammer_free: '🏯 已启用古建免费神锤特权（今日剩余 {left} 次）！',
      toast_clear_max: '🧹 本关底部清空暂存限用 1 次！',
      toast_clear_empty: '当前备用孔为空，无需清空暂存！',
      toast_double_ok: '🎉 双倍楠木与秘传图纸已入库！',
      toast_expand_ok: '🎉 成功扩充至 {cap} 个备用螺丝孔位！',
      toast_hammer_aim: '🔨 鲁班神锤已就绪：点击任意挡路木板敲碎！',
      toast_clear_ok: '🧹 已将 {moved} 颗螺丝移至场外托盘，备用孔全空！',
      toast_cy_lack: '金丝楠木或秘传图纸不足，继续闯关即可掉落！',
      toast_cy_ok: '🏯 恭喜落成「{name}」！永久增益已激活！',
      toast_coin_lack_pack: '🪙 营造赏银不足 80，通关与古建赐福均可获得赏银！',
      toast_pack_ok: '📦 成功采购建材包：金丝楠木 +16、秘传图纸 +1！',
      toast_restart: '↻ 已重置第 {lv} 关',
      toast_nick_empty: '请输入有效的匠师名号！',
      toast_nick_saved: '✓ 已保存昵称「{nick}」并上传全服榜！',
      toast_coin_lack_revive: '🪙 赏银不足 90，无法使用赏银复活！',
      toast_lang_switched: '已切换为简体中文',
      default_nick_prefix: '鲁班传人#'
    },
    en: {
      page_title: 'Mortise & Screw Jam · Eastern Woodcraft Puzzle',
      sdk_app_name: 'Mortise & Screw Jam',
      safe_brand: 'MORTISE & PAVILION · WOODCRAFT JAM',
      btn_levels: 'Levels',
      btn_levels_title: 'Level Atlas',
      btn_help_title: 'How to Play',
      btn_sound_title: 'Toggle Sound',
      btn_restart_title: 'Restart Level',
      btn_lang_title: '切换中文 / Switch Language',
      btn_lang_label: '中',
      meta_res_title: 'Collect Nanmu Timber, Blueprints & Coins to restore the Pavilion',
      meta_courtyard: 'Pavilion',
      meta_rank: 'Rank',
      meta_rank_title: 'Global Master Leaderboard',
      hammer_banner: 'Mallet Ready: Tap any blocking timber plate to smash it!',
      badge_ad_free: 'Free',
      badge_max: 'MAX',
      prop_expand_name: '+1 Hole',
      prop_expand_sub: 'Slots {cur}/7',
      prop_expand_sub_max: 'Full 7/7',
      prop_hammer_name: 'Mallet',
      prop_hammer_sub: 'Smash Plate',
      prop_hammer_sub_free: 'Free Smash',
      badge_free_hammer: '🎁 Free×{n}',
      prop_clear_name: 'Clear Tray',
      prop_clear_sub: 'Move to Tray',
      hud_level: 'Lv. {lv}',
      hud_score: '{score} pts',
      tier_super_hard: '💀 Super ×2',
      tier_hard: '🔥 Hard ×1.5',
      tier_relief: '✨ Relax',
      tier_label_tutorial: 'Tutorial',
      tier_label_relief: 'Relaxing',
      tier_label_normal: 'Standard',
      tier_label_hard: 'Hard',
      tier_label_super_hard: 'Super Hard',
      crisis_badge: '⚠️ Buffer Slots Full',
      crisis_title: 'Buffer Full · Revive Now?',
      crisis_desc: 'Progress {pct}% · {plates} plates left ({screws} screws).',
      crisis_progress: 'True Level Progress {pct}%',
      crisis_quota: 'Revives left: Ad {ad}/1 · Coins {coin}/1',
      crisis_btn_ad: '🎬 Watch Ad to Revive (Clear Buffer) · 1/lv',
      crisis_btn_coin: '🪙 Spend 90 Coins to Revive (Clear) · 1/lv',
      crisis_btn_coin_low: '🪙 Need 90 Coins to Revive ({coins} left)',
      crisis_btn_abandon: '↻ Give Up & Restart Level',
      crisis_fail_badge: '💥 Level Failed',
      crisis_fail_title: 'No Revives Remaining',
      crisis_fail_desc: 'Progress {pct}%. Both Ad and Coin revives used — try again!',
      crisis_btn_retry: '↻ Retry Level',
      win_grand_title: '🏆 Grandmaster · All {total} Cleared!',
      win_title: 'Level {lv} Clear{tag}',
      win_tag_super_hard: ' · 💀 Super ×2',
      win_tag_hard: ' · 🔥 Hard ×1.5',
      win_stats: '{sec}s · {plates} plates cleared · Score {score}',
      win_loot_title: '🏯 First-Clear Pavilion Loot',
      win_loot_title_mul: '🏯 First-Clear Loot (Bonus ×{mul})',
      win_loot_title_practice: '🪵 Practice Replay (+3 Timber, no coins/BP)',
      win_loot_wood: '🪵 Timber',
      win_loot_bp: '📜 Blueprint',
      win_loot_coins: '🪙 Coins',
      win_double_btn: '🎬 Watch Ad for ×2 Timber & Blueprints',
      win_double_done: '✓ ×2 Loot Claimed! Restore Pavilion',
      win_courtyard_up: '🏯 Pavilion Upgrade Ready! (Tap ●)',
      win_courtyard_go: '🏯 Pavilion Workshop ({pct}%)',
      win_next_btn: 'Next Level (Lv. {lv}) ▶',
      win_next_replay: 'Replay Level 1 ▶',
      win_levels_btn: '☰ All Levels',
      cy_title: '🏯 Pavilion Workshop',
      cy_progress: '{pct}% Restored ({stage}/6)',
      cy_buff_zero: '✨ Restore Stage 1 Plinth for permanent +30 Coins per clear!',
      cy_buff_active: '👑 Active Boons: {tags}',
      cy_tab_stage: 'Stg {stage}',
      cy_cost: 'Cost: 🪵{wood} · 📜{bp}',
      cy_badge_built: '✓ Restored',
      cy_btn_all_built: '🏯 All 6 Pavilion Stages Restored!',
      cy_btn_built_next: '✓ Done · Select Stage {next}',
      cy_badge_ready: '🔨 Ready to Build',
      cy_badge_need: '⏳ Gather Materials',
      cy_btn_upgrade: '🔨 Spend 🪵{wood} 📜{bp} · Restore Now!',
      cy_btn_shortage: 'Need 🪵{wood} · 📜{bp} more (Clear Levels)',
      cy_badge_locked: '🔒 Restore Previous First',
      cy_btn_locked: '🔒 Restore Stage {next} First',
      cy_pack_btn: '🪙 80 Coins → Supply Pack (+16🪵 +1📜)',
      cy_pack_btn_low: '🪙 Need 80 Coins for Pack ({coins})',
      rank_title: '🏆 Master Leaderboard',
      rank_loading: '☁️ Syncing global ranks...',
      rank_online: '☁️ Live Cloud Rank',
      rank_offline: '📴 Offline Rank',
      rank_nick_placeholder: 'Enter your Master Crafter name',
      rank_save_btn: 'Save',
      rank_my_strip: '👤 {nick} · Rank #{rank} · Lv. {lv} · Pavilion {stage}/6',
      rank_stage_max: '🏯 6/6 Grandmaster',
      rank_stage_n: '🏯 Pavilion {stage}/6',
      rank_stage_0: '🪵 Apprentice',
      rank_tag_me: ' (You)',
      rank_tag_cloud: ' · Global',
      rank_score_lv: 'Lv. {lv}',
      level_modal_title: 'Level Atlas · {total} Stages',
      level_unlock_summary: 'Unlocked {unlocked} / {total} · Solver-verified, linear progression',
      level_page_range: 'Lv. {start} – {end}',
      level_prev_page: '◀ Prev',
      level_next_page: 'Next ▶',
      level_playable: 'Play',
      help_title: '🔩 30-Second Guide',
      help_s1_title: 'Tap Screws → Match Top Box',
      help_s1_desc: 'Check the top box color and <strong>tap</strong> matching screws on the boards. Pack 3 to seal a box — clear every plate to win!',
      help_s2_title: 'Clear Top Plates · Single-Pin Swing',
      help_s2_desc: 'Dimmed dashed screws are blocked by an upper plate. Unscrew top layers first; a plate with 1 pin left swings clear by gravity!',
      help_s3_title: '5 Buffer Holes Hold Extras',
      help_s3_desc: 'Off-color screws wait in the 5 middle holes and auto-fly up when their box arrives. Warning: <strong>filling all 5 loses!</strong>',
      help_got_it: 'Got It — Start Unscrewing ▶',
      ad_skip: '⏩ Skip & Claim',
      ad_tag: 'Simulated Rewarded Video · Telemetry Active',
      ad_cancel: '✕ Close & Cancel',
      ad_countdown: 'Rewarded Ad · {sec}s left',
      ad_reward_prefix: 'Reward: {name}',
      ad_reward_expand: '➕ +1 Buffer Hole',
      ad_reward_hammer: '🔨 Mallet Smash (Break any plate)',
      ad_reward_clear: '🧹 Clear Buffer to Overflow Tray',
      ad_reward_crisis_clear: '🎬 Revive (Clear Buffer · 1/lv)',
      ad_reward_double_loot: '🪵📜 ×2 Timber & Blueprints',
      ad_reward_default: 'Workshop Gift',
      box_next: 'Next · {color}',
      box_more: '+{n}',
      box_final: '✨ Final Box! Go!',
      box_target: 'Target: {color}',
      box_sealed: '✓ Sealed!',
      buf_near_full: '⚠️ Only {left} buffer left! Prioritize active box color!',
      buf_tut: '5 middle holes hold off-color screws (5/5 = Fail)',
      buf_normal: 'Buffer ({occ}/{cap}) · Unscrew & clear stages for Pavilion loot',
      float_swing: 'Swinging!',
      float_blocked: 'Blocked by upper plate!',
      float_combo: 'Combo ×{combo} +{score} +🪵{wood}',
      float_sealed: 'Sealed +{score} +🪵1',
      float_smash: '🔨 Smashed! +🪵3',
      float_drop_bp: '+🪵{wood} +📜Blueprint',
      float_drop_wood: '+🪵{wood}',
      plaque_text: 'CRAFT',
      tut_tap_here: '👆 Tap Here',
      tut1_step1_main: '👆 Tap this [Crimson Screw] to pack the Red Box!',
      tut1_step1_sub: 'Match 3 to seal the box · Clear all plates to win',
      tut1_step2_main: '👆 Tap the remaining [Crimson Screws] to drop the top plate!',
      tut1_step2_sub: '{left} more Crimson screw(s) to seal the box',
      tut1_step3_main: '🎉 Plate dropped! Tap 3 [Cobalt Screws] for the Blue Box!',
      tut1_step3_sub: 'Clearing upper plates unlocks the screws beneath',
      tut1_step4_main: '✨ Final step: Tap 3 [Jade Screws] to clear the board!',
      tut1_step4_sub: 'Fill this last box to win the stage',
      tut2_step1_main: '👆 Tap this [Crimson Screw] to trigger a single-pin swing!',
      tut2_step1_sub: 'With 1 pin left, gravity swings the plate out of the way',
      tut2_step2_main: '⏳ Watch it swing! Wait until the hidden screw clears',
      tut2_step2_sub: 'Swept areas stay blocked while the bar is swinging',
      tut2_step3_main: '🎉 Cleared! Tap the newly uncovered [Crimson Screw]!',
      tut2_step3_sub: 'Fill the top Crimson Box to proceed',
      tut2_step4_main: '✨ Follow the top box color to clear the rest!',
      tut2_step4_sub: 'Single-pin plates swing clear automatically',
      tut3_step1_main: '👆 Blue is blocked! Tap a [Crimson Screw] into the buffer',
      tut3_step1_sub: 'Off-color screws wait in the 5 middle holes (5/5 = Fail)',
      tut3_step2_main: '✨ Fill the Cobalt Box so buffered Crimson screws auto-fly up!',
      tut3_step2_sub: 'Tap Cobalt screws now to seal the Blue Box',
      toast_locked: '🔒 Clear Level {lv} first to unlock!',
      toast_locked_target: '🔒 Clear Level {unlocked} first to unlock Level {target}!',
      toast_hammer_pick: '🔨 Tap a timber plate on the board to smash it!',
      toast_expand_max: 'Buffer slots already at max (7 holes)!',
      toast_hammer_max: '🔨 Max 2 Mallets per level reached!',
      toast_hammer_ready: '🔨 Mallet is active — tap any plate!',
      toast_hammer_empty: 'No plates remaining to smash!',
      toast_hammer_free: '🏯 Free Pavilion Mallet used ({left} left today)!',
      toast_clear_max: '🧹 Tray Clear is limited to 1 use per level!',
      toast_clear_empty: 'Buffer is already empty!',
      toast_double_ok: '🎉 ×2 Timber & Blueprints claimed!',
      toast_expand_ok: '🎉 Expanded to {cap} buffer holes!',
      toast_hammer_aim: '🔨 Mallet Ready: Tap any blocking plate to smash!',
      toast_clear_ok: '🧹 Moved {moved} screw(s) to overflow tray!',
      toast_cy_lack: 'Not enough Timber or Blueprints — clear more stages!',
      toast_cy_ok: '🏯 Restored "{name}"! Permanent boon active!',
      toast_coin_lack_pack: '🪙 Need 80 Coins for a Supply Pack!',
      toast_pack_ok: '📦 Bought Supply Pack: +16 Timber, +1 Blueprint!',
      toast_restart: '↻ Level {lv} restarted',
      toast_nick_empty: 'Please enter a valid crafter name!',
      toast_nick_saved: '✓ Saved "{nick}" & synced to leaderboard!',
      toast_coin_lack_revive: '🪙 Need 90 Coins to revive!',
      toast_lang_switched: 'Switched to English',
      default_nick_prefix: 'Luban#'
    }
  };

  function normalizeLang(raw) {
    if (!raw) return null;
    var s = String(raw).trim().toLowerCase();
    if (!s) return null;
    if (s.indexOf('zh') === 0 || s === 'cn') return 'zh';
    return 'en';
  }

  function detectInitialLang() {
    try {
      if (global.location && global.location.search) {
        var m = global.location.search.match(/[?&]lang=([^&#]+)/i);
        if (m && m[1]) {
          var q = normalizeLang(decodeURIComponent(m[1]));
          if (q) return q;
        }
      }
    } catch (e) {}

    try {
      var saved = global.localStorage && global.localStorage.getItem(STORAGE_KEY);
      if (saved) {
        var normSaved = normalizeLang(saved);
        if (normSaved) return normSaved;
      }
    } catch (e) {}

    try {
      if (global.LubanAndroidBridge && typeof global.LubanAndroidBridge.getDefaultLang === 'function') {
        var bridgeLang = normalizeLang(global.LubanAndroidBridge.getDefaultLang());
        if (bridgeLang) return bridgeLang;
      }
    } catch (e) {}

    try {
      var navLang = (global.navigator && (global.navigator.language || global.navigator.userLanguage)) || '';
      if (navLang) return normalizeLang(navLang);
    } catch (e) {}

    return 'zh';
  }

  var currentLang = detectInitialLang();

  function getLang() {
    return currentLang;
  }

  function isEn() {
    return currentLang === 'en';
  }

  function syncBodyState() {
    if (typeof document === 'undefined') return;
    if (document.documentElement) {
      document.documentElement.lang = currentLang === 'en' ? 'en' : 'zh-CN';
    }
    if (document.body) {
      if (currentLang === 'en') {
        document.body.classList.add('lang-en');
      } else {
        document.body.classList.remove('lang-en');
      }
    }
  }

  function setLang(lang) {
    var next = normalizeLang(lang) || 'zh';
    currentLang = next;
    try {
      if (global.localStorage) {
        global.localStorage.setItem(STORAGE_KEY, currentLang);
      }
    } catch (e) {}
    syncBodyState();
    return currentLang;
  }

  function toggleLang() {
    return setLang(currentLang === 'en' ? 'zh' : 'en');
  }

  function t(key, vars) {
    var dict = STRINGS[currentLang] || STRINGS.zh;
    var tpl = dict[key];
    if (tpl === undefined) {
      tpl = STRINGS.zh[key];
    }
    if (tpl === undefined) return key;
    if (!vars) return tpl;
    return String(tpl).replace(/\{(\w+)\}/g, function (_, k) {
      return vars[k] !== undefined ? String(vars[k]) : '';
    });
  }

  function getColorName(colorId) {
    var idx = Math.max(0, Math.floor(colorId || 0)) % 7;
    return currentLang === 'en' ? EN_COLORS[idx] : ZH_COLORS[idx];
  }

  function getLevelTitle(levelNum, tier, zhTitle) {
    if (currentLang !== 'en') {
      return zhTitle || ('第 ' + levelNum + ' 关');
    }
    if (levelNum === 1) return 'First Mortise · Layer Occlusion';
    if (levelNum === 2) return 'Single-Pin Swing · Gravity Clear';
    if (levelNum === 3) return 'Buffer Slots · Auto-Drain';
    var chapterIdx = Math.min(EN_CHAPTER_TITLES.length - 1, Math.floor((levelNum - 1) / 26));
    var motifIdx = (levelNum * 7 + chapterIdx * 3) % EN_LEVEL_MOTIFS.length;
    var base = EN_CHAPTER_TITLES[chapterIdx] + ' · ' + EN_LEVEL_MOTIFS[motifIdx];
    if (tier === 'super_hard') return base + ' [Super Hard]';
    if (tier === 'hard') return base + ' [Hard]';
    if (tier === 'relief') return base + ' [Relax]';
    return base;
  }

  function getKnowledgeCard(card) {
    if (!card) return null;
    if (currentLang !== 'en') return card;
    var enCard = EN_KNOWLEDGE_CARDS[card.id];
    return enCard || card;
  }

  function getCourtyardStage(stageNum) {
    var list = COURTYARD_STAGES[currentLang] || COURTYARD_STAGES.zh;
    return list[Math.max(0, Math.min(list.length - 1, (stageNum || 1) - 1))];
  }

  function getNpcMasterName(entryKey, fallback) {
    if (currentLang === 'en' && NPC_NAMES.en[entryKey]) {
      return NPC_NAMES.en[entryKey];
    }
    return fallback;
  }

  function getFakeAds() {
    return FAKE_ADS[currentLang] || FAKE_ADS.zh;
  }

  function applyDomTranslations(root) {
    if (typeof document === 'undefined') return;
    syncBodyState();
    document.title = t('page_title');
    var scope = root || document;

    var textNodes = scope.querySelectorAll('[data-i18n]');
    for (var i = 0; i < textNodes.length; i++) {
      var el = textNodes[i];
      el.textContent = t(el.getAttribute('data-i18n'));
    }

    var htmlNodes = scope.querySelectorAll('[data-i18n-html]');
    for (var j = 0; j < htmlNodes.length; j++) {
      var hel = htmlNodes[j];
      hel.innerHTML = t(hel.getAttribute('data-i18n-html'));
    }

    var titleNodes = scope.querySelectorAll('[data-i18n-title]');
    for (var k = 0; k < titleNodes.length; k++) {
      var tel = titleNodes[k];
      tel.setAttribute('title', t(tel.getAttribute('data-i18n-title')));
    }

    var phNodes = scope.querySelectorAll('[data-i18n-placeholder]');
    for (var m = 0; m < phNodes.length; m++) {
      var pel = phNodes[m];
      pel.setAttribute('placeholder', t(pel.getAttribute('data-i18n-placeholder')));
    }
  }

  var exported = {
    STORAGE_KEY: STORAGE_KEY,
    EN_KNOWLEDGE_CARDS: EN_KNOWLEDGE_CARDS,
    EN_CHAPTER_TITLES: EN_CHAPTER_TITLES,
    EN_LEVEL_MOTIFS: EN_LEVEL_MOTIFS,
    getLang: getLang,
    isEn: isEn,
    setLang: setLang,
    toggleLang: toggleLang,
    t: t,
    getColorName: getColorName,
    getLevelTitle: getLevelTitle,
    getKnowledgeCard: getKnowledgeCard,
    getCourtyardStage: getCourtyardStage,
    getNpcMasterName: getNpcMasterName,
    getFakeAds: getFakeAds,
    applyDomTranslations: applyDomTranslations
  };

  global.LubanI18n = exported;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = exported;
  }
})(typeof window !== 'undefined' ? window : globalThis);
