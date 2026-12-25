(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory();
  } else {
    root.DeskCatalog = factory();
  }
})(typeof self !== "undefined" ? self : this, function () {
  "use strict";

  /* ==================== 局外养成硬上限与合规配置 ==================== */
  const META_MAX_DAMAGE_MUL = 1.45;
  const MAX_WEAPON_STAR = 5;
  const MAX_REVIVES_PER_RUN = 1;

  /* ==================== 8 大标签系统 ==================== */
  const TAGS_DB = {
    caffeine: { id: "caffeine", name: "咖啡因", icon: "☕", color: "#38bdf8" },
    electric: { id: "electric", name: "电器", icon: "⚡", color: "#facc15" },
    stationery: { id: "stationery", name: "文具", icon: "📎", color: "#60a5fa" },
    plant: { id: "plant", name: "绿植", icon: "🌿", color: "#4ade80" },
    audio: { id: "audio", name: "声学", icon: "🎧", color: "#c084fc" },
    defense: { id: "defense", name: "防护", icon: "🛡️", color: "#34d399" },
    economy: { id: "economy", name: "摸鱼财", icon: "💰", color: "#fbbf24" },
    catalyst: { id: "catalyst", name: "配件", icon: "⚗️", color: "#B8862D" }
  };

  /* ==================== 5 档稀有度与权重 ==================== */
  const RARITIES_DB = {
    common: { id: "common", name: "普通", color: "#94a3b8", shopWeight: 50, gachaWeight: 50 },
    rare: { id: "rare", name: "精良", color: "#34d399", shopWeight: 30, gachaWeight: 30 },
    epic: { id: "epic", name: "稀有", color: "#60a5fa", shopWeight: 15, gachaWeight: 15 },
    legendary: { id: "legendary", name: "传说", color: "#fbbf24", shopWeight: 5, gachaWeight: 5 },
    evolved: { id: "evolved", name: "进化", color: "#f472b6", shopWeight: 0, gachaWeight: 0 }
  };

  const TIER_INFO = {
    1: { name: "普通", color: "#94a3b8", dmgMul: 1 },
    2: { name: "精良", color: "#34d399", dmgMul: 1.9 },
    3: { name: "稀有蓝", color: "#60a5fa", dmgMul: 3.6 },
    4: { name: "史诗紫", color: "#c084fc", dmgMul: 6.8 },
    5: { name: "传说金", color: "#fde047", dmgMul: 12.8 }
  };

  /* ==================== 32 件职场神装（26 基础可购 + 6 进化终极） ==================== */
  const WEAPONS_DB = {
    // --- 原 8 件重做 ---
    americano: {
      id: "americano",
      name: "冰美式浓缩",
      shortName: "冰美式",
      emoji: "☕",
      rarity: "common",
      tags: ["caffeine"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 11,
      cooldown: 0.92,
      baseDamage: 6,
      shotCount: 2,
      critRate: 0.08,
      pierce: 1,
      behavior: "spread",
      category: "single",
      color: "#38bdf8",
      role: "attack_synergy",
      synergyNotes: ["adjacent_speed"],
      desc: "发射2连提神冰弹；联动：上下左右相邻装备攻速+14%（可升级），不再垄断输出。"
    },
    keyboard: {
      id: "keyboard",
      name: "青轴机械键盘",
      shortName: "青轴键盘",
      emoji: "⌨️",
      rarity: "rare",
      tags: ["electric", "stationery"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 16,
      cooldown: 0.68,
      baseDamage: 16,
      critRate: 0.34,
      pierce: 2,
      behavior: "keycap",
      category: "single",
      color: "#60a5fa",
      role: "attack",
      desc: "高速发射键帽穿透弹幕（可穿透2只怪），自带34%高暴击率！"
    },
    pan: {
      id: "pan",
      name: "不粘甩锅盾",
      shortName: "甩锅盾",
      emoji: "🍳",
      rarity: "epic",
      tags: ["defense"],
      shapeLabel: "2×2 方块",
      cells: [[0, 0], [0, 1], [1, 0], [1, 1]],
      price: 24,
      cooldown: 1.72,
      baseDamage: 26,
      critRate: 0.14,
      shieldGain: 12,
      pierce: 99,
      behavior: "boomerang",
      category: "aoe",
      color: "#34d399",
      role: "attack_shield",
      desc: "投出回旋平底锅横扫全场，每次出锅为工位恢复护盾值！"
    },
    cactus: {
      id: "cactus",
      name: "防辐射仙人掌",
      shortName: "仙人掌",
      emoji: "🌵",
      rarity: "common",
      tags: ["plant"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 11,
      cooldown: 0.94,
      baseDamage: 9,
      poisonDps: 8,
      critRate: 0.1,
      pierce: 1,
      behavior: "homing_poison",
      category: "dot",
      color: "#4ade80",
      role: "attack_dot",
      desc: "发射自动追踪毒刺，命中叠加4秒防辐射剧毒持续掉血！"
    },
    headphones: {
      id: "headphones",
      name: "降噪耳机力场",
      shortName: "降噪耳机",
      emoji: "🎧",
      rarity: "epic",
      tags: ["audio", "electric"],
      shapeLabel: "L型 3格",
      cells: [[0, 0], [1, 0], [1, 1]],
      price: 20,
      cooldown: 1.5,
      baseDamage: 24,
      critRate: 0.12,
      slowFactor: 0.45,
      knockback: 34,
      aoeRadius: 88,
      behavior: "shockwave",
      category: "control",
      color: "#c084fc",
      role: "control",
      desc: "释放重低音声波震退圈，大范围减速45%并强力震退近身怪！"
    },
    printer: {
      id: "printer",
      name: "暴走打印机",
      shortName: "打印机",
      emoji: "🖨️",
      rarity: "rare",
      tags: ["electric", "stationery"],
      shapeLabel: "2×1 竖条",
      cells: [[0, 0], [1, 0]],
      price: 18,
      cooldown: 1.62,
      baseDamage: 34,
      blastRadius: 66,
      critRate: 0.15,
      behavior: "bomb",
      category: "aoe",
      color: "#fb923c",
      role: "aoe",
      desc: "向怪群密集处投掷巨型A4纸炸弹，引发大范围爆破伤害！"
    },
    luckycat: {
      id: "luckycat",
      name: "摸鱼招财猫",
      shortName: "招财猫",
      emoji: "🧧",
      rarity: "rare",
      tags: ["economy"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 15,
      cooldown: 1.05,
      baseDamage: 12,
      critRate: 0.16,
      goldPerWave: 6,
      behavior: "coin_toss",
      category: "single",
      color: "#fbbf24",
      role: "economy",
      desc: "重做：投掷铜钱攻击敌人（补足基础输出），每波结束固定产出6金币补贴（约40%收益，2.5波回本）。"
    },
    charger: {
      id: "charger",
      name: "氮化镓快充头",
      shortName: "快充头",
      emoji: "🔋",
      rarity: "rare",
      tags: ["electric"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 15,
      cooldown: 1.12,
      baseDamage: 14,
      critRate: 0.16,
      rowColDmgBonus: 0.25,
      behavior: "arc_zap",
      category: "single",
      color: "#facc15",
      role: "synergy",
      synergyNotes: ["row_col_dmg"],
      desc: "百瓦超频核心！同行或同列武器伤害+25%（电器额外+8%），兼顾高频电弧输出。"
    },

    // --- 新增 14 件常规/羁绊/控制/经济道具 ---
    stapler: {
      id: "stapler",
      name: "重型订书机",
      shortName: "订书机",
      emoji: "📎",
      rarity: "common",
      tags: ["stationery"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 10,
      cooldown: 0.85,
      baseDamage: 12,
      critRate: 0.18,
      pierce: 1,
      behavior: "bullet",
      category: "single",
      color: "#93c5fd",
      role: "attack",
      desc: "扎实稳健的钢钉点射，文具套装的可靠基石。"
    },
    sticky_note: {
      id: "sticky_note",
      name: "便利贴飞镖",
      shortName: "便利贴",
      emoji: "🗒️",
      rarity: "common",
      tags: ["stationery"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 11,
      cooldown: 1.05,
      baseDamage: 6,
      shotCount: 3,
      critRate: 0.14,
      pierce: 1,
      behavior: "spread",
      category: "single",
      color: "#fde047",
      role: "attack",
      desc: "一次性甩出3张荧光便利贴，高效清理近身杂兵。"
    },
    matcha: {
      id: "matcha",
      name: "宇治抹茶拿铁",
      shortName: "抹茶拿铁",
      emoji: "🍵",
      rarity: "common",
      tags: ["caffeine", "plant"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 12,
      cooldown: 1.08,
      baseDamage: 8,
      poisonDps: 5,
      critRate: 0.1,
      pierce: 1,
      behavior: "homing_poison",
      category: "dot",
      color: "#86efac",
      role: "attack_synergy",
      synergyNotes: ["adjacent_speed"],
      desc: "双修咖啡因与绿植！附带轻度茶毒与相邻+10%攻速光环。"
    },
    blue_glasses: {
      id: "blue_glasses",
      name: "防蓝光护目镜",
      shortName: "蓝光镜",
      emoji: "👓",
      rarity: "rare",
      tags: ["defense", "stationery"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 15,
      cooldown: 1.15,
      baseDamage: 17,
      critRate: 0.28,
      pierce: 2,
      behavior: "laser_bolt",
      category: "single",
      color: "#67e8f9",
      role: "attack_synergy",
      synergyNotes: ["diagonal_crit"],
      desc: "对角线联动：对角相邻武器暴击率+14%、暴伤+20%，自身发射聚焦射线。"
    },
    ruler: {
      id: "ruler",
      name: "不锈钢直尺",
      shortName: "钢直尺",
      emoji: "📏",
      rarity: "rare",
      tags: ["stationery"],
      shapeLabel: "1×3 长条",
      cells: [[0, 0], [0, 1], [0, 2]],
      price: 19,
      cooldown: 1.12,
      baseDamage: 24,
      critRate: 0.22,
      pierce: 3,
      behavior: "pierce_beam",
      category: "single",
      color: "#cbd5e1",
      role: "attack_synergy",
      synergyNotes: ["same_row_pierce"],
      desc: "直线对齐联动：同行弹幕武器穿透+1、攻速+8%，自身射出贯穿钢尺剑气！"
    },
    pothos: {
      id: "pothos",
      name: "工位常青绿萝",
      shortName: "工位绿萝",
      emoji: "🌿",
      rarity: "common",
      tags: ["plant"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 14,
      cooldown: 1.05,
      baseDamage: 11,
      poisonDps: 9,
      waveHeal: 4,
      critRate: 0.1,
      pierce: 1,
      behavior: "homing_poison",
      category: "dot",
      color: "#22c55e",
      role: "attack_dot",
      synergyNotes: ["plant_ecosystem"],
      desc: "绿植生态联动：邻格绿植越多毒伤越强（每邻格+18%），每波还为工位回复4点SAN。"
    },
    mini_fan: {
      id: "mini_fan",
      name: "桌面涡轮小风扇",
      shortName: "小风扇",
      emoji: "🌀",
      rarity: "common",
      tags: ["electric", "audio"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 11,
      cooldown: 1.38,
      baseDamage: 10,
      critRate: 0.1,
      slowFactor: 0.35,
      knockback: 22,
      aoeRadius: 68,
      behavior: "shockwave",
      category: "control",
      color: "#a5f3fc",
      role: "control",
      desc: "吹散前排急躁需求的气流波，附带35%减速与轻度击退。"
    },
    thermos: {
      id: "thermos",
      name: "枸杞保温杯",
      shortName: "保温杯",
      emoji: "🫖",
      rarity: "common",
      tags: ["defense", "caffeine"],
      shapeLabel: "2×1 竖条",
      cells: [[0, 0], [1, 0]],
      price: 14,
      cooldown: 1.45,
      baseDamage: 14,
      critRate: 0.1,
      shieldGain: 8,
      pierce: 1,
      behavior: "shield_bolt",
      category: "single",
      color: "#fca5a5",
      role: "attack_shield",
      synergyNotes: ["shield_to_dmg"],
      desc: "工位护盾联动：每次开火补充8点护盾，当前护盾越高自身输出越猛！"
    },
    shredder: {
      id: "shredder",
      name: "碎纸风暴机",
      shortName: "碎纸机",
      emoji: "🌪️",
      rarity: "epic",
      tags: ["electric", "stationery"],
      shapeLabel: "2×2 方块",
      cells: [[0, 0], [0, 1], [1, 0], [1, 1]],
      price: 24,
      cooldown: 1.65,
      baseDamage: 44,
      blastRadius: 74,
      critRate: 0.16,
      behavior: "bomb",
      category: "aoe",
      color: "#fb7185",
      role: "aoe",
      desc: "吞吐海量废纸的大范围爆破重装，专克分裂怪潮。"
    },
    ergo_chair: {
      id: "ergo_chair",
      name: "人体工学靠枕",
      shortName: "工学靠枕",
      emoji: "🪑",
      rarity: "rare",
      tags: ["defense"],
      shapeLabel: "L型 3格",
      cells: [[0, 0], [1, 0], [1, 1]],
      price: 18,
      cooldown: 1.55,
      baseDamage: 18,
      critRate: 0.12,
      shieldGain: 14,
      slowFactor: 0.3,
      knockback: 26,
      aoeRadius: 72,
      behavior: "shockwave",
      category: "control",
      color: "#34d399",
      role: "attack_shield",
      synergyNotes: ["shield_to_dmg"],
      desc: "护盾联动核心！生成厚实护盾并震退前排，护盾同时转化为额外打击伤害。"
    },
    mouse_macro: {
      id: "mouse_macro",
      name: "宏定义鼠标",
      shortName: "宏鼠标",
      emoji: "🖱️",
      rarity: "rare",
      tags: ["electric"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 13,
      cooldown: 0.56,
      baseDamage: 9,
      critRate: 0.24,
      pierce: 1,
      behavior: "bullet",
      category: "single",
      color: "#fbbf24",
      role: "attack",
      desc: "每秒疯狂连点的宏按键弹幕，完美吃满咖啡与快充加成。"
    },
    stylus_pen: {
      id: "stylus_pen",
      name: "压感触控笔",
      shortName: "触控笔",
      emoji: "✏️",
      rarity: "rare",
      tags: ["stationery", "electric"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 16,
      cooldown: 0.88,
      baseDamage: 19,
      critRate: 0.3,
      pierce: 2,
      behavior: "laser_bolt",
      category: "single",
      color: "#a78bfa",
      role: "attack",
      desc: "高精准像素笔锋射线，兼具穿透与高暴击。"
    },
    bluetooth_spk: {
      id: "bluetooth_spk",
      name: "桌面蓝牙音箱",
      shortName: "蓝牙音箱",
      emoji: "🔊",
      rarity: "epic",
      tags: ["audio", "electric"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 18,
      cooldown: 1.48,
      baseDamage: 22,
      critRate: 0.14,
      slowFactor: 0.42,
      knockback: 28,
      aoeRadius: 78,
      behavior: "shockwave",
      category: "control",
      color: "#c084fc",
      role: "control",
      desc: "高频低音脉冲圈，对前排群体造成持续压制与击退。"
    },
    expense_form: {
      id: "expense_form",
      name: "加急报销单夹",
      shortName: "报销单夹",
      emoji: "🧾",
      rarity: "legendary",
      tags: ["economy", "stationery"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 24,
      cooldown: 1.5,
      baseDamage: 28,
      blastRadius: 56,
      critRate: 0.16,
      goldPerWave: 9,
      behavior: "bomb",
      category: "aoe",
      color: "#fbbf24",
      role: "economy",
      desc: "每波自动批复+9金币报销款，并向密集怪群甩出爆破单据。"
    },

    // --- 4 件配件（可上场提供光环，也可拖到指定基础神装上进化） ---
    espresso_shot: {
      id: "espresso_shot",
      name: "四倍浓缩液",
      shortName: "浓缩液",
      emoji: "🧪",
      rarity: "rare",
      tags: ["caffeine", "catalyst"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 16,
      cooldown: 1.25,
      baseDamage: 12,
      critRate: 0.15,
      pierce: 1,
      behavior: "bullet",
      category: "single",
      color: "#f472b6",
      role: "catalyst",
      synergyNotes: ["catalyst_aura"],
      desc: "配件：可拖到【冰美式】或【降噪耳机】上进化！单放时相邻武器攻速+12%、暴击+8%。"
    },
    overclock_chip: {
      id: "overclock_chip",
      name: "超频散热片",
      shortName: "散热片",
      emoji: "💾",
      rarity: "epic",
      tags: ["electric", "catalyst"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 19,
      cooldown: 1.2,
      baseDamage: 15,
      critRate: 0.18,
      pierce: 1,
      behavior: "arc_zap",
      category: "single",
      color: "#f472b6",
      role: "catalyst",
      synergyNotes: ["catalyst_aura"],
      desc: "配件：可拖到【青轴键盘】或【甩锅盾】上进化！单放时相邻武器攻速+12%、暴击+8%。"
    },
    ink_cartridge: {
      id: "ink_cartridge",
      name: "工业碳粉盒",
      shortName: "碳粉盒",
      emoji: "🖤",
      rarity: "rare",
      tags: ["stationery", "catalyst"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 16,
      cooldown: 1.32,
      baseDamage: 13,
      critRate: 0.14,
      pierce: 1,
      behavior: "bullet",
      category: "single",
      color: "#f472b6",
      role: "catalyst",
      synergyNotes: ["catalyst_aura"],
      desc: "配件：可拖到【暴走打印机】上进化！单放时相邻武器攻速+12%、暴击+8%。"
    },
    fertilizer: {
      id: "fertilizer",
      name: "摸鱼营养液",
      shortName: "营养液",
      emoji: "🧬",
      rarity: "rare",
      tags: ["plant", "catalyst"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 16,
      cooldown: 1.28,
      baseDamage: 11,
      poisonDps: 5,
      critRate: 0.12,
      pierce: 1,
      behavior: "homing_poison",
      category: "dot",
      color: "#f472b6",
      role: "catalyst",
      synergyNotes: ["catalyst_aura"],
      desc: "配件：可拖到【仙人掌】上进化！单放时相邻武器攻速+12%、暴击+8%。"
    },

    // --- 6 件进化终极神装（仅通过催化合成获得） ---
    cold_brew_cannon: {
      id: "cold_brew_cannon",
      name: "液氮冰滴加农",
      shortName: "冰滴加农",
      emoji: "🧊",
      rarity: "evolved",
      tags: ["caffeine", "electric"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 28,
      cooldown: 0.72,
      baseDamage: 15,
      shotCount: 4,
      critRate: 0.16,
      pierce: 2,
      behavior: "spread",
      category: "single",
      color: "#22d3ee",
      role: "attack_synergy",
      synergyNotes: ["adjacent_speed"],
      desc: "合体终极件！4连穿透极寒冰弹，相邻装备攻速+28%！"
    },
    quantum_keyboard: {
      id: "quantum_keyboard",
      name: "客制化光轴矩阵",
      shortName: "光轴矩阵",
      emoji: "⚡",
      rarity: "evolved",
      tags: ["electric", "stationery"],
      shapeLabel: "1×2 横条",
      cells: [[0, 0], [0, 1]],
      price: 34,
      cooldown: 0.5,
      baseDamage: 26,
      critRate: 0.48,
      pierce: 4,
      behavior: "keycap",
      category: "single",
      color: "#818cf8",
      role: "attack",
      desc: "合体终极件！48%超高暴击率、4次穿透的光速键帽暴雨！"
    },
    laser_copier: {
      id: "laser_copier",
      name: "高速激光复印炮",
      shortName: "激光复印",
      emoji: "🔥",
      rarity: "evolved",
      tags: ["electric", "stationery"],
      shapeLabel: "2×1 竖条",
      cells: [[0, 0], [1, 0]],
      price: 34,
      cooldown: 1.28,
      baseDamage: 62,
      blastRadius: 92,
      critRate: 0.22,
      behavior: "bomb",
      category: "aoe",
      color: "#f97316",
      role: "aoe",
      desc: "合体终极件！超大范围高热碳粉爆破，瞬间蒸发分裂怪群！"
    },
    venus_desk_trap: {
      id: "venus_desk_trap",
      name: "食人魔绿萝王",
      shortName: "食人绿萝",
      emoji: "🪴",
      rarity: "evolved",
      tags: ["plant"],
      shapeLabel: "1×1 单格",
      cells: [[0, 0]],
      price: 28,
      cooldown: 0.72,
      baseDamage: 16,
      poisonDps: 20,
      critRate: 0.18,
      pierce: 2,
      behavior: "homing_poison",
      category: "dot",
      color: "#10b981",
      role: "attack_dot",
      synergyNotes: ["plant_ecosystem"],
      desc: "合体终极件！双倍追踪毒刺叠加超高剧毒，兼具绿植生态共振！"
    },
    titanium_wok: {
      id: "titanium_wok",
      name: "钛合金反射甩锅",
      shortName: "钛金甩锅",
      emoji: "🛡️",
      rarity: "evolved",
      tags: ["defense", "electric"],
      shapeLabel: "2×2 方块",
      cells: [[0, 0], [0, 1], [1, 0], [1, 1]],
      price: 42,
      cooldown: 1.35,
      baseDamage: 46,
      critRate: 0.2,
      shieldGain: 24,
      pierce: 99,
      behavior: "boomerang",
      category: "aoe",
      color: "#2dd4bf",
      role: "attack_shield",
      synergyNotes: ["shield_to_dmg"],
      desc: "合体终极件！每次横扫恢复24点护盾，并将护盾直接转化为巨额伤害！"
    },
    subwoofer_array: {
      id: "subwoofer_array",
      name: "工位低音炮矩阵",
      shortName: "低音炮阵",
      emoji: "🎛️",
      rarity: "evolved",
      tags: ["audio", "caffeine"],
      shapeLabel: "L型 3格",
      cells: [[0, 0], [1, 0], [1, 1]],
      price: 36,
      cooldown: 1.25,
      baseDamage: 38,
      critRate: 0.2,
      slowFactor: 0.62,
      knockback: 52,
      aoeRadius: 112,
      behavior: "shockwave",
      category: "control",
      color: "#e879f9",
      role: "control",
      desc: "合体终极件！112范围强控声波震退，62%深度减速令需求寸步难行！"
    }
  };

  const WEAPONS_ORDER = Object.keys(WEAPONS_DB);
  const SHOP_POOL_ORDER = WEAPONS_ORDER.filter(function (id) {
    return WEAPONS_DB[id].rarity !== "evolved";
  });

  /* ==================== 6 条「基础道具 + 催化 → 进化」配方 ==================== */
  const EVOLUTION_RECIPES = [
    { base: "americano", catalyst: "espresso_shot", result: "cold_brew_cannon", name: "液氮冰滴加农" },
    { base: "keyboard", catalyst: "overclock_chip", result: "quantum_keyboard", name: "客制化光轴矩阵" },
    { base: "printer", catalyst: "ink_cartridge", result: "laser_copier", name: "高速激光复印炮" },
    { base: "cactus", catalyst: "fertilizer", result: "venus_desk_trap", name: "食人魔绿萝王" },
    { base: "pan", catalyst: "overclock_chip", result: "titanium_wok", name: "钛合金反射甩锅" },
    { base: "headphones", catalyst: "espresso_shot", result: "subwoofer_array", name: "工位低音炮矩阵" }
  ];

  /* ==================== 6 组标签套装共鸣 + 8 种位置联动定义 ==================== */
  const TAG_SYNERGIES = {
    caffeine: { tag: "caffeine", name: "提神续命", thresholds: [2, 4], bonuses: [0.08, 0.18], stat: "speed", desc: "全队攻速 +8% / +18%" },
    electric: { tag: "electric", name: "超频供电", thresholds: [2, 4], bonuses: [0.1, 0.22], stat: "dmg", desc: "全队伤害 +10% / +22%" },
    stationery: { tag: "stationery", name: "强迫症文具", thresholds: [2, 4], bonuses: [0.1, 0.2], stat: "crit", desc: "全队暴击率 +10% / +20%" },
    plant: { tag: "plant", name: "绿植生态", thresholds: [2, 4], bonuses: [0.2, 0.45], stat: "poison", desc: "中毒伤害 +20% / +45%" },
    defense: { tag: "defense", name: "甩锅护体", thresholds: [2, 4], bonuses: [0.15, 0.35], stat: "shield", desc: "护盾获取 +15% / +35%" },
    audio: { tag: "audio", name: "沉浸降噪", thresholds: [2, 4], bonuses: [0.15, 0.3], stat: "control", desc: "声波范围与减速 +15% / +30%" }
  };

  const LINK_SYNERGY_DOCS = [
    { id: "adjacent_speed", name: "1. 提神攻速光环", icon: "☕", desc: "冰美式/抹茶/液氮冰滴使上下左右相邻装备攻速提升。" },
    { id: "row_col_dmg", name: "2. 十字超频供电", icon: "🔋", desc: "氮化镓快充头使同行或同列武器伤害提升（电器标签额外+8%）。" },
    { id: "diagonal_crit", name: "3. 对角聚焦暴击", icon: "👓", desc: "防蓝光护目镜使对角线相邻武器暴击率+14%、暴伤+20%。" },
    { id: "same_row_pierce", name: "4. 直线贯穿对齐", icon: "📏", desc: "不锈钢直尺使同行弹幕武器穿透+1、攻速+8%。" },
    { id: "plant_ecosystem", name: "5. 绿植生态共振", icon: "🌿", desc: "绿植道具每紧邻1个其他绿植，自身剧毒与伤害+18%。" },
    { id: "shield_to_dmg", name: "6. 护盾转伤反击", icon: "🛡️", desc: "保温杯/工学靠枕/钛金甩锅按当前护盾提供最高+32%额外伤害。" },
    { id: "catalyst_aura", name: "7. 催化超频场", icon: "⚗️", desc: "任意配件在场时，上下左右相邻武器攻速+12%、暴击+8%。" },
    { id: "tag_sets", name: "8. 同标签套装共鸣", icon: "🏷️", desc: "背包内集齐2件/4件同标签道具，激活全局攻速/增伤/暴击/毒伤/护盾/控制共鸣。" }
  ];

  /* ==================== 5 种职场「职位」初始套装 ==================== */
  const ROLES_DB = {
    coder: {
      id: "coder",
      name: "全栈码农",
      icon: "💻",
      startGold: 42,
      extraExpandTokens: 0,
      passiveName: "咖啡驱动开发",
      passiveDesc: "所有【咖啡因】与【电器】标签武器额外获得 +8% 攻速。",
      starterItems: [
        { type: "americano", level: 1, r: 2, c: 1, rotation: 0 },
        { type: "keyboard", level: 1, r: 2, c: 2, rotation: 0 }
      ]
    },
    pm: {
      id: "pm",
      name: "画饼产品",
      icon: "📊",
      startGold: 46,
      extraExpandTokens: 1,
      passiveName: "跨部门对齐",
      passiveDesc: "初始多带1个扩容块，且所有【文具】与【范围爆破】武器伤害 +10%。",
      starterItems: [
        { type: "printer", level: 1, r: 1, c: 1, rotation: 0 },
        { type: "sticky_note", level: 1, r: 2, c: 2, rotation: 0 }
      ]
    },
    ops: {
      id: "ops",
      name: "摸鱼行政",
      icon: "🧧",
      startGold: 48,
      extraExpandTokens: 0,
      passiveName: "预算审批大师",
      passiveDesc: "每波通关额外 +6 金币，【摸鱼财】道具产出提升 +20%。",
      starterItems: [
        { type: "luckycat", level: 1, r: 2, c: 1, rotation: 0 },
        { type: "stapler", level: 1, r: 2, c: 2, rotation: 0 }
      ]
    },
    designer: {
      id: "designer",
      name: "视觉设计",
      icon: "🎨",
      startGold: 42,
      extraExpandTokens: 0,
      passiveName: "像素级洁癖",
      passiveDesc: "全队暴击率 +8%，【声学】与【触控】类道具额外 +12% 伤害。",
      starterItems: [
        { type: "stylus_pen", level: 1, r: 2, c: 1, rotation: 0 },
        { type: "mini_fan", level: 1, r: 1, c: 1, rotation: 0 }
      ]
    },
    qa: {
      id: "qa",
      name: "铁面测试",
      icon: "🛡️",
      startGold: 44,
      extraExpandTokens: 0,
      passiveName: "零容忍防线",
      passiveDesc: "工位最大SAN +20，每波开局自带18点护盾且【绿植】毒伤 +15%。",
      starterItems: [
        { type: "thermos", level: 1, r: 1, c: 1, rotation: 0 },
        { type: "cactus", level: 1, r: 2, c: 2, rotation: 0 }
      ]
    }
  };
  const ROLES_ORDER = ["coder", "pm", "ops", "designer", "qa"];

  /* ==================== 怪物图鉴与确定性波次配置 ==================== */
  const ENEMIES_DB = {
    doc: {
      id: "doc",
      name: "临时改稿小怪",
      emoji: "📄",
      hp: 42,
      speed: 26,
      radius: 13,
      damage: 10,
      gold: 3,
      color: "#e2e8f0"
    },
    bug: {
      id: "bug",
      name: "祖传乱码Bug",
      emoji: "🐛",
      hp: 26,
      speed: 56,
      radius: 11,
      damage: 8,
      gold: 3,
      dasher: true,
      color: "#f43f5e"
    },
    voice: {
      id: "voice",
      name: "连环夺命语音",
      emoji: "📞",
      hp: 64,
      speed: 24,
      radius: 15,
      damage: 12,
      gold: 4,
      splitter: true,
      color: "#4ade80"
    },
    voice_mini: {
      id: "voice_mini",
      name: "60秒未读语音",
      emoji: "💬",
      hp: 20,
      speed: 46,
      radius: 9.5,
      damage: 5,
      gold: 1,
      color: "#86efac"
    },
    ppt: {
      id: "ppt",
      name: "画饼PPT精",
      emoji: "📊",
      hp: 115,
      speed: 19,
      radius: 16,
      damage: 16,
      gold: 6,
      color: "#fb923c"
    },
    boss: {
      id: "boss",
      name: "周五晚八点紧急需求王",
      emoji: "👹",
      hp: 760,
      speed: 14,
      radius: 26,
      damage: 34,
      gold: 45,
      isBoss: true,
      color: "#ef4444"
    }
  };

  function buildWavePlan(waveNum) {
    const isBossWave = waveNum % 5 === 0;
    const hpScale = Math.pow(1.23, waveNum - 1) * (waveNum > 10 ? 1 + (waveNum - 10) * 0.14 : 1);
    const list = [];

    const totalNormal = Math.min(54, 9 + waveNum * 4);
    for (let i = 0; i < totalNormal; i++) {
      let type = "doc";
      const roll = (i * 37 + waveNum * 13) % 100;
      if (waveNum === 8) {
        // 第 8 波重点投放分裂怪潮，检验 AOE 构筑与战后诊断
        if (roll < 52) type = "voice";
        else if (roll < 74) type = "bug";
        else if (roll < 88) type = "ppt";
      } else {
        if (waveNum >= 2 && roll < 28) {
          type = "bug";
        } else if (waveNum >= 3 && roll >= 28 && roll < 50) {
          type = "voice";
        } else if (waveNum >= 4 && roll >= 50 && roll < 64) {
          type = "ppt";
        }
      }
      const interval = Math.max(0.28, 0.92 - waveNum * 0.045);
      list.push({
        type: type,
        delay: Number((i * interval + (type === "bug" ? 0.15 : 0)).toFixed(4)),
        hpScale: hpScale
      });
    }

    if (isBossWave) {
      const bossScale = waveNum === 5 ? 1 : waveNum === 10 ? 2.45 : Math.pow(1.3, waveNum - 5);
      list.push({
        type: "boss",
        delay: Number(Math.min(5.5, totalNormal * 0.25).toFixed(4)),
        hpScale: bossScale
      });
    }

    list.sort(function (a, b) {
      return a.delay - b.delay;
    });
    return {
      wave: waveNum,
      isBossWave: isBossWave,
      spawns: list,
      clearGold: 16 + waveNum * 4 + (isBossWave ? 22 : 0)
    };
  }

  /* ==================== 肉鸽词条池（三选一） ==================== */
  const PERKS_DB = [
    {
      id: "crit_master",
      icon: "💥",
      title: "键盘侠暴击觉醒",
      desc: "全员暴击率 +20%，暴击伤害倍率额外 +30%！",
      apply: function (perks) {
        perks.bonusCrit = (perks.bonusCrit || 0) + 0.2;
        perks.bonusCritDmg = (perks.bonusCritDmg || 0) + 0.3;
      }
    },
    {
      id: "double_americano",
      icon: "🧊",
      title: "双倍冰美式续命",
      desc: "咖啡因相邻攻速光环翻倍，且冰美式/冰滴每次额外散射 +1 颗冰弹！",
      once: true,
      apply: function (perks) {
        perks.doubleAmericano = true;
      }
    },
    {
      id: "extra_pierce",
      icon: "⚡",
      title: "颗粒度穿透对齐",
      desc: "所有直射弹幕的穿透次数 +1，群怪清理效率飙升！",
      apply: function (perks) {
        perks.bonusPierce = (perks.bonusPierce || 0) + 1;
      }
    },
    {
      id: "shop_discount",
      icon: "🏷️",
      title: "行政内购折扣卡",
      desc: "商店刷新费用永久减半（最低1金币），且立即补贴 +22 金币！",
      once: true,
      apply: function (perks, state) {
        perks.shopDiscount = true;
        if (state) state.gold += 22;
      }
    },
    {
      id: "super_charger",
      icon: "🔌",
      title: "百瓦氮化镓超频",
      desc: "氮化镓快充头行列增伤额外 +18%，全体武器伤害 +10%！",
      apply: function (perks) {
        perks.superCharger = (perks.superCharger || 0) + 1;
        perks.globalDmg = (perks.globalDmg || 0) + 0.1;
      }
    },
    {
      id: "shield_master",
      icon: "🛡️",
      title: "资深甩锅防御学",
      desc: "每波迎战自带 30 点初始护盾，且护盾类道具回复量 +50%！",
      apply: function (perks) {
        perks.startShield = (perks.startShield || 0) + 30;
        perks.shieldBoost = (perks.shieldBoost || 0) + 0.5;
      }
    },
    {
      id: "toxic_spread",
      icon: "☠️",
      title: "防辐射绿植传染",
      desc: "绿植剧毒伤害提升 +60%，中毒怪物阵亡时溅射周围毒伤！",
      apply: function (perks) {
        perks.poisonBoost = (perks.poisonBoost || 0) + 0.6;
        perks.poisonExplode = true;
      }
    },
    {
      id: "bass_field",
      icon: "🎧",
      title: "主动降噪结界",
      desc: "声学冲击波范围扩大 +30%，震退距离提升 +30%！",
      apply: function (perks) {
        perks.bassBoost = (perks.bassBoost || 0) + 0.3;
      }
    },
    {
      id: "a4_storm",
      icon: "🖨️",
      title: "经费燃烧A4轰炸",
      desc: "爆炸道具范围 +30%，全体装备攻击速度额外 +10%！",
      apply: function (perks) {
        perks.blastBoost = (perks.blastBoost || 0) + 0.3;
        perks.globalSpeed = (perks.globalSpeed || 0) + 0.1;
      }
    },
    {
      id: "overtime_subsidy",
      icon: "🧧",
      title: "三倍加班补贴令",
      desc: "立即领取 +30 金币，且摸鱼财与波次结算金币产出 +30%！",
      apply: function (perks, state) {
        perks.goldBoost = (perks.goldBoost || 0) + 1;
        if (state) state.gold += 30;
      }
    }
  ];

  /* ==================== 合规赞助文案（不含真实品牌） ==================== */
  const SPONSOR_ADS = [
    { icon: "🪑", slogan: "「护腰大师人体工学椅（虚构赞助）」连打十波需求腰不酸！" },
    { icon: "🧴", slogan: "「工位浓密生姜洗发水（虚构赞助）」守护每一根程序员秀发！" },
    { icon: "☕", slogan: "「超浓冻干冰美式（虚构赞助）」一秒提神，Bug自动退散！" },
    { icon: "💆", slogan: "「颈椎脉冲按摩仪（虚构赞助）」带薪摸鱼必备解压神器！" }
  ];

  /* ==================== 茶水间补给配比说明与适龄提示 ==================== */
  const GACHA_RATES = {
    title: "茶水间补给配比说明",
    tiers: [
      { rarity: "common", label: "普通道具碎片", probability: "50.0%" },
      { rarity: "rare", label: "精良道具碎片", probability: "30.0%" },
      { rarity: "epic", label: "稀有道具碎片", probability: "15.0%" },
      { rarity: "legendary", label: "传说道具碎片", probability: "5.0%" }
    ],
    jackpotRule: "每份补给 78% 含 3–5 枚碎片，22% 含 6–8 枚高倍碎片；批量开启10份至少含 2 份高倍碎片。",
    metaCapNotice: "公平竞技承诺：所有局外职级、专精与天赋总增伤严格封顶于 +45%（1.45×），技术构筑决定上限。",
    minorNotice: "适龄提示（8+）：茶水间补给仅使用局内免费获取的虚拟「摸鱼钻石」，无任何真实充值入口；请理性娱乐，注意护眼休息。"
  };

  /* ==================== 局外职级与天赋（严格限幅，总增伤 ≤ 1.45×） ==================== */
  const CORP_RANKS = [
    { id: "intern", idx: 0, name: "实习生", icon: "🌱", minLv: 0, globalDmgBonus: 0, badgeColor: "#94a3b8" },
    { id: "specialist", idx: 1, name: "专员", icon: "💼", minLv: 3, globalDmgBonus: 0.04, badgeColor: "#34d399" },
    { id: "expert", idx: 2, name: "资深专家", icon: "🎖️", minLv: 8, globalDmgBonus: 0.08, badgeColor: "#60a5fa" },
    { id: "director", idx: 3, name: "部门总监", icon: "👑", minLv: 15, globalDmgBonus: 0.12, badgeColor: "#c084fc" },
    { id: "partner", idx: 4, name: "摸鱼合伙人", icon: "🐉", minLv: 22, globalDmgBonus: 0.16, badgeColor: "#fde047" }
  ];

  const TALENTS_DB = [
    {
      id: "init_gold",
      icon: "💰",
      name: "开局启动经费",
      maxLv: 5,
      costs: [15, 25, 40, 60, 85],
      shortEffect: function (lv) {
        return "开局初始金币 +" + lv * 6;
      },
      desc: "每升1级，开局初始金币 +6（上限 +30💰，不破坏局内经济节奏）！"
    },
    {
      id: "max_shield",
      icon: "🛡️",
      name: "工位防弹隔断",
      maxLv: 5,
      costs: [15, 25, 40, 60, 85],
      shortEffect: function (lv) {
        return "护盾上限 +" + lv * 10 + "% · 防线HP +" + lv * 6;
      },
      desc: "适度提升护盾上限与最大SAN防线血量，每波开战获赠少量护盾。"
    },
    {
      id: "crit_dmg",
      icon: "💥",
      name: "全体暴伤觉醒",
      maxLv: 5,
      costs: [18, 30, 45, 65, 90],
      shortEffect: function (lv) {
        return "全体暴伤 +" + lv * 5 + "% · 暴击 +" + lv * 1 + "%";
      },
      desc: "稳健提升背包武器暴击伤害与触发率（上限 +25% 暴伤 / +5% 暴击）。"
    },
    {
      id: "lucky_merge",
      icon: "⚡",
      name: "二合一越级跳阶",
      maxLv: 5,
      costs: [20, 35, 55, 80, 110],
      shortEffect: function (lv) {
        return "二合一跳级率 " + lv * 3 + "%";
      },
      desc: "二合一升阶时有概率触发越级晋升，上限 15%！"
    },
    {
      id: "coffee_aura",
      icon: "☕",
      name: "特浓咖啡光环",
      maxLv: 5,
      costs: [18, 30, 45, 65, 90],
      shortEffect: function (lv) {
        return "咖啡攻速光环 +" + (lv * 1.5).toFixed(1) + "%";
      },
      desc: "温和强化咖啡因道具对相邻神装的攻速加成光环（上限 +7.5%）。"
    },
    {
      id: "free_refresh",
      icon: "🔄",
      name: "免费商店刷新",
      maxLv: 5,
      costs: [15, 28, 42, 62, 88],
      shortEffect: function (lv) {
        return "每局免费刷新 " + Math.min(3, Math.ceil(lv * 0.6)) + " 次";
      },
      desc: "每局开战获赠免费刷新商店次数（上限 3 次）。"
    }
  ];

  function getTotalTalentLevels(meta) {
    if (!meta || !meta.talents) return 0;
    let sum = 0;
    for (let i = 0; i < TALENTS_DB.length; i++) {
      sum += Math.min(TALENTS_DB[i].maxLv, Math.max(0, meta.talents[TALENTS_DB[i].id] || 0));
    }
    return sum;
  }

  function getCorpRankInfo(meta) {
    const totalLv = getTotalTalentLevels(meta);
    let cur = CORP_RANKS[0];
    let next = null;
    for (let i = 0; i < CORP_RANKS.length; i++) {
      if (totalLv >= CORP_RANKS[i].minLv) {
        cur = CORP_RANKS[i];
        next = CORP_RANKS[i + 1] || null;
      }
    }
    return {
      current: cur,
      next: next,
      totalLv: totalLv,
      globalDmgBonus: cur.globalDmgBonus
    };
  }

  function getWeaponMetaStar(typeId, meta) {
    if (!meta || !meta.weaponStars) return 1;
    return Math.min(MAX_WEAPON_STAR, Math.max(1, meta.weaponStars[typeId] || 1));
  }

  function getWeaponMetaMul(typeId, meta) {
    const star = getWeaponMetaStar(typeId, meta);
    // 每阶 +4%，最高 5 阶 = 1.16x
    return 1 + (star - 1) * 0.04;
  }

  function getEffectiveMetaDamageMul(typeId, meta) {
    const rankInfo = getCorpRankInfo(meta);
    const rankMul = 1 + (rankInfo.globalDmgBonus || 0);
    const starMul = getWeaponMetaMul(typeId, meta);
    return Math.min(META_MAX_DAMAGE_MUL, Number((rankMul * starMul).toFixed(4)));
  }

  function getShardCostForNextStar(currentStar) {
    if (currentStar >= MAX_WEAPON_STAR) return 999;
    return currentStar * 4;
  }

  function calcMetaPower(meta) {
    const totalTal = getTotalTalentLevels(meta);
    let totalStars = 0;
    for (let i = 0; i < WEAPONS_ORDER.length; i++) {
      totalStars += getWeaponMetaStar(WEAPONS_ORDER[i], meta);
    }
    return 100 + totalTal * 15 + (totalStars - WEAPONS_ORDER.length) * 18;
  }

  const MetaHelper = {
    META_MAX_DAMAGE_MUL: META_MAX_DAMAGE_MUL,
    MAX_WEAPON_STAR: MAX_WEAPON_STAR,
    MAX_REVIVES_PER_RUN: MAX_REVIVES_PER_RUN,
    getTotalTalentLevels: getTotalTalentLevels,
    getCorpRankInfo: getCorpRankInfo,
    getWeaponMetaStar: getWeaponMetaStar,
    getWeaponMetaMul: getWeaponMetaMul,
    getEffectiveMetaDamageMul: getEffectiveMetaDamageMul,
    getShardCostForNextStar: getShardCostForNextStar,
    calcMetaPower: calcMetaPower
  };

  return {
    META_MAX_DAMAGE_MUL: META_MAX_DAMAGE_MUL,
    MAX_WEAPON_STAR: MAX_WEAPON_STAR,
    MAX_REVIVES_PER_RUN: MAX_REVIVES_PER_RUN,
    TAGS_DB: TAGS_DB,
    RARITIES_DB: RARITIES_DB,
    TIER_INFO: TIER_INFO,
    WEAPONS_DB: WEAPONS_DB,
    WEAPONS_ORDER: WEAPONS_ORDER,
    SHOP_POOL_ORDER: SHOP_POOL_ORDER,
    EVOLUTION_RECIPES: EVOLUTION_RECIPES,
    TAG_SYNERGIES: TAG_SYNERGIES,
    LINK_SYNERGY_DOCS: LINK_SYNERGY_DOCS,
    ROLES_DB: ROLES_DB,
    ROLES_ORDER: ROLES_ORDER,
    ENEMIES_DB: ENEMIES_DB,
    PERKS_DB: PERKS_DB,
    SPONSOR_ADS: SPONSOR_ADS,
    GACHA_RATES: GACHA_RATES,
    CORP_RANKS: CORP_RANKS,
    TALENTS_DB: TALENTS_DB,
    buildWavePlan: buildWavePlan,
    MetaHelper: MetaHelper
  };
});
