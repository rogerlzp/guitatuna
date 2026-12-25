/* global window, module */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module === 'object' && module && module.exports) {
    module.exports = api;
  }
  if (root) {
    root.MarketCore = api;
  }
})(typeof window !== 'undefined' ? window : (typeof global !== 'undefined' ? global : this), function () {
  'use strict';

  var MAX_STAGING_SLOTS = 3;
  var DEFAULT_FREE_SHAKES = 3;
  var BOOSTER_LIMITS = {
    moveOut: 1,
    autoMatch: 1,
    superToss: 2,
    revive: 1
  };

  // ==================== 1. 确定性 PRNG 与种子系统 ====================
  function hashSeed(str) {
    var s = String(str || 'market-default');
    var h = 2166136261;
    for (var i = 0; i < s.length; i++) {
      h ^= s.charCodeAt(i);
      h = Math.imul(h, 16777619);
    }
    return h >>> 0;
  }

  function createRng(seed) {
    var a = typeof seed === 'number' ? (seed >>> 0) : hashSeed(seed);
    if (a === 0) a = 0x6d2b79f5;
    return function () {
      a |= 0;
      a = (a + 0x6d2b79f5) | 0;
      var t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  function makeLevelSeed(levelNum, themeId, variant) {
    var lv = Math.max(1, parseInt(levelNum, 10) || 1);
    var th = String(themeId || 'school_shop');
    var v = parseInt(variant, 10) || 0;
    return 'LV' + lv + '-' + th + '-' + v + '-' + (hashSeed(lv + ':' + th + ':' + v) % 100000).toString(36).toUpperCase();
  }

  function deriveShakeRng(levelSeed, shakeSeq) {
    return createRng(hashSeed(String(levelSeed || 'seed') + '#shake#' + String(shakeSeq || 0)));
  }

  // ==================== 2. 36 种无版权怀旧物品目录与相似度矩阵 ====================
  var ITEM_CATALOG_META = [
    { id: 'goose_boss', name: '镇店招财鹅', shortTag: '招财鹅', isBoss: true, shape: 'round' },
    { id: 'crispy_noodle', name: '香脆干脆面', shortTag: '干脆面', isBoss: false, shape: 'squircle' },
    { id: 'bubble_gum', name: '草莓泡泡糖', shortTag: '泡泡糖', isBoss: false, shape: 'squircle' },
    { id: 'tin_frog', name: '发条铁皮蛙', shortTag: '铁皮蛙', isBoss: false, shape: 'round' },
    { id: 'orange_soda', name: '橘子味汽水', shortTag: '橘子水', isBoss: false, shape: 'capsuleV' },
    { id: 'flashlight', name: '老式手电筒', shortTag: '手电筒', isBoss: false, shape: 'capsuleH' },
    { id: 'brick_game', name: '像素小掌机', shortTag: '小掌机', isBoss: false, shape: 'capsuleV' },
    { id: 'rabbit_candy', name: '醇香大奶糖', shortTag: '大奶糖', isBoss: false, shape: 'capsuleH' },
    { id: 'spicy_strip', name: '香辣小辣条', shortTag: '小辣条', isBoss: false, shape: 'squircle' },
    { id: 'enamel_mug', name: '怀旧搪瓷杯', shortTag: '搪瓷杯', isBoss: false, shape: 'squircle' },
    { id: 'haw_flakes', name: '酸甜山楂片', shortTag: '山楂片', isBoss: false, shape: 'round' },
    { id: 'water_rings', name: '水中套圈机', shortTag: '套圈机', isBoss: false, shape: 'squircle' },
    { id: 'marble_ball', name: '彩色玻璃珠', shortTag: '玻璃珠', isBoss: false, shape: 'round' },
    { id: 'pop_candy', name: '噼啪跳跳糖', shortTag: '跳跳糖', isBoss: false, shape: 'squircle' },
    { id: 'umbrella_choc', name: '小伞巧克力', shortTag: '伞巧克', isBoss: false, shape: 'capsuleV' },
    { id: 'cassette_tape', name: '复古双轮磁带', shortTag: '老磁带', isBoss: false, shape: 'capsuleH' },
    { id: 'floral_water', name: '清凉花露水', shortTag: '花露水', isBoss: false, shape: 'capsuleV' },
    { id: 'tiger_balm', name: '薄荷清凉油', shortTag: '清凉油', isBoss: false, shape: 'round' },
    { id: 'whistle_candy', name: '薄荷口哨糖', shortTag: '口哨糖', isBoss: false, shape: 'round' },
    { id: 'yo_yo', name: '炫彩溜溜球', shortTag: '溜溜球', isBoss: false, shape: 'round' },
    { id: 'slap_bracelet', name: '彩色啪啪圈', shortTag: '啪啪圈', isBoss: false, shape: 'capsuleH' },
    { id: 'paper_cap_gun', name: '节日红响炮', shortTag: '红响炮', isBoss: false, shape: 'round' },
    { id: 'auto_pencil_box', name: '按键文具盒', shortTag: '文具盒', isBoss: false, shape: 'capsuleH' },
    { id: 'eraser_scented', name: '水果香橡皮', shortTag: '香橡皮', isBoss: false, shape: 'squircle' },
    { id: 'plasticine_fig', name: '酸甜萝卜丝', shortTag: '萝卜丝', isBoss: false, shape: 'capsuleV' },
    { id: 'mosquito_coil', name: '螺旋老蚊香', shortTag: '老蚊香', isBoss: false, shape: 'round' },
    { id: 'shuttlecock', name: '五彩花毽子', shortTag: '花毽子', isBoss: false, shape: 'capsuleV' },
    { id: 'mini_tv', name: '天线小彩电', shortTag: '小彩电', isBoss: false, shape: 'squircle' },
    { id: 'yarn_ball', name: '大红毛线团', shortTag: '毛线团', isBoss: false, shape: 'round' },
    { id: 'dried_fish', name: '香辣小鱼干', shortTag: '小鱼干', isBoss: false, shape: 'capsuleH' },
    // 6 种视觉干扰物（高相似度配对）
    { id: 'lemon_soda', name: '柠檬味汽水', shortTag: '柠檬水', isBoss: false, shape: 'capsuleV', distractorFor: 'orange_soda' },
    { id: 'mint_candy', name: '冰爽薄荷糖', shortTag: '薄荷糖', isBoss: false, shape: 'capsuleH', distractorFor: 'rabbit_candy' },
    { id: 'peach_candy', name: '水蜜桃软糖', shortTag: '桃软糖', isBoss: false, shape: 'squircle', distractorFor: 'bubble_gum' },
    { id: 'plum_flakes', name: '话梅小圆片', shortTag: '话梅片', isBoss: false, shape: 'round', distractorFor: 'haw_flakes' },
    { id: 'spinning_top', name: '木纹老陀螺', shortTag: '老陀螺', isBoss: false, shape: 'round', distractorFor: 'yo_yo' },
    { id: 'retro_radio', name: '袖珍收音机', shortTag: '收音机', isBoss: false, shape: 'capsuleH', distractorFor: 'cassette_tape' }
  ];

  // 预设可控相似干扰对（阶段二 tile_similarity.py 运行后将同步精确图像向量 cosine similarity）
  var DISTRACTOR_PAIR_DEFS = [
    ['orange_soda', 'lemon_soda', 0.84],
    ['rabbit_candy', 'mint_candy', 0.83],
    ['bubble_gum', 'peach_candy', 0.85],
    ['haw_flakes', 'plum_flakes', 0.82],
    ['yo_yo', 'spinning_top', 0.80],
    ['cassette_tape', 'retro_radio', 0.79]
  ];

  // 由 tile_similarity.py --sync-engine 回填或保留默认矩阵
  var SIMILARITY_MATRIX = {
    'auto_pencil_box|brick_game': 0.8580,
    'auto_pencil_box|bubble_gum': 0.6330,
    'auto_pencil_box|cassette_tape': 0.8929,
    'auto_pencil_box|crispy_noodle': 0.4066,
    'auto_pencil_box|dried_fish': 0.4245,
    'auto_pencil_box|enamel_mug': 0.4775,
    'auto_pencil_box|eraser_scented': 0.5150,
    'auto_pencil_box|flashlight': 0.5951,
    'auto_pencil_box|floral_water': 0.5144,
    'auto_pencil_box|goose_boss': 0.4561,
    'auto_pencil_box|haw_flakes': 0.4866,
    'auto_pencil_box|lemon_soda': 0.4449,
    'auto_pencil_box|marble_ball': 0.6017,
    'auto_pencil_box|mini_tv': 0.6936,
    'auto_pencil_box|mint_candy': 0.5425,
    'auto_pencil_box|mosquito_coil': 0.5101,
    'auto_pencil_box|orange_soda': 0.3835,
    'auto_pencil_box|paper_cap_gun': 0.4173,
    'auto_pencil_box|peach_candy': 0.5124,
    'auto_pencil_box|plasticine_fig': 0.4321,
    'auto_pencil_box|plum_flakes': 0.4653,
    'auto_pencil_box|pop_candy': 0.6882,
    'auto_pencil_box|rabbit_candy': 0.5309,
    'auto_pencil_box|retro_radio': 0.7110,
    'auto_pencil_box|shuttlecock': 0.6451,
    'auto_pencil_box|slap_bracelet': 0.8090,
    'auto_pencil_box|spicy_strip': 0.4000,
    'auto_pencil_box|spinning_top': 0.8636,
    'auto_pencil_box|tiger_balm': 0.5185,
    'auto_pencil_box|tin_frog': 0.5280,
    'auto_pencil_box|umbrella_choc': 0.4549,
    'auto_pencil_box|water_rings': 0.7138,
    'auto_pencil_box|whistle_candy': 0.4410,
    'auto_pencil_box|yarn_ball': 0.6866,
    'auto_pencil_box|yo_yo': 0.9298,
    'brick_game|bubble_gum': 0.7118,
    'brick_game|cassette_tape': 0.8925,
    'brick_game|crispy_noodle': 0.4933,
    'brick_game|dried_fish': 0.4830,
    'brick_game|enamel_mug': 0.5781,
    'brick_game|eraser_scented': 0.4297,
    'brick_game|flashlight': 0.4303,
    'brick_game|floral_water': 0.4514,
    'brick_game|goose_boss': 0.5481,
    'brick_game|haw_flakes': 0.5723,
    'brick_game|lemon_soda': 0.4458,
    'brick_game|marble_ball': 0.4811,
    'brick_game|mini_tv': 0.7997,
    'brick_game|mint_candy': 0.3866,
    'brick_game|mosquito_coil': 0.4068,
    'brick_game|orange_soda': 0.5137,
    'brick_game|paper_cap_gun': 0.5092,
    'brick_game|peach_candy': 0.6127,
    'brick_game|plasticine_fig': 0.5550,
    'brick_game|plum_flakes': 0.5531,
    'brick_game|pop_candy': 0.7862,
    'brick_game|rabbit_candy': 0.4630,
    'brick_game|retro_radio': 0.7484,
    'brick_game|shuttlecock': 0.7451,
    'brick_game|slap_bracelet': 0.6183,
    'brick_game|spicy_strip': 0.5218,
    'brick_game|spinning_top': 0.9500,
    'brick_game|tiger_balm': 0.4145,
    'brick_game|tin_frog': 0.4189,
    'brick_game|umbrella_choc': 0.5921,
    'brick_game|water_rings': 0.5923,
    'brick_game|whistle_candy': 0.4121,
    'brick_game|yarn_ball': 0.7649,
    'brick_game|yo_yo': 0.8972,
    'bubble_gum|cassette_tape': 0.6938,
    'bubble_gum|crispy_noodle': 0.6198,
    'bubble_gum|dried_fish': 0.5983,
    'bubble_gum|enamel_mug': 0.7115,
    'bubble_gum|eraser_scented': 0.4646,
    'bubble_gum|flashlight': 0.4319,
    'bubble_gum|floral_water': 0.4397,
    'bubble_gum|goose_boss': 0.6227,
    'bubble_gum|haw_flakes': 0.6687,
    'bubble_gum|lemon_soda': 0.5092,
    'bubble_gum|marble_ball': 0.4052,
    'bubble_gum|mini_tv': 0.7651,
    'bubble_gum|mint_candy': 0.4556,
    'bubble_gum|mosquito_coil': 0.4055,
    'bubble_gum|orange_soda': 0.6003,
    'bubble_gum|paper_cap_gun': 0.6109,
    'bubble_gum|peach_candy': 0.7357,
    'bubble_gum|plasticine_fig': 0.6384,
    'bubble_gum|plum_flakes': 0.6538,
    'bubble_gum|pop_candy': 0.7846,
    'bubble_gum|rabbit_candy': 0.5834,
    'bubble_gum|retro_radio': 0.7153,
    'bubble_gum|shuttlecock': 0.9309,
    'bubble_gum|slap_bracelet': 0.5526,
    'bubble_gum|spicy_strip': 0.6493,
    'bubble_gum|spinning_top': 0.6800,
    'bubble_gum|tiger_balm': 0.4095,
    'bubble_gum|tin_frog': 0.3963,
    'bubble_gum|umbrella_choc': 0.6760,
    'bubble_gum|water_rings': 0.5170,
    'bubble_gum|whistle_candy': 0.4797,
    'bubble_gum|yarn_ball': 0.7171,
    'bubble_gum|yo_yo': 0.6368,
    'cassette_tape|crispy_noodle': 0.5084,
    'cassette_tape|dried_fish': 0.5403,
    'cassette_tape|enamel_mug': 0.5617,
    'cassette_tape|eraser_scented': 0.4652,
    'cassette_tape|flashlight': 0.5194,
    'cassette_tape|floral_water': 0.4650,
    'cassette_tape|goose_boss': 0.5546,
    'cassette_tape|haw_flakes': 0.5538,
    'cassette_tape|lemon_soda': 0.4528,
    'cassette_tape|marble_ball': 0.5031,
    'cassette_tape|mini_tv': 0.7740,
    'cassette_tape|mint_candy': 0.4786,
    'cassette_tape|mosquito_coil': 0.4645,
    'cassette_tape|orange_soda': 0.4903,
    'cassette_tape|paper_cap_gun': 0.5018,
    'cassette_tape|peach_candy': 0.5735,
    'cassette_tape|plasticine_fig': 0.5505,
    'cassette_tape|plum_flakes': 0.5570,
    'cassette_tape|pop_candy': 0.7293,
    'cassette_tape|rabbit_candy': 0.5292,
    'cassette_tape|retro_radio': 0.8411,
    'cassette_tape|shuttlecock': 0.7132,
    'cassette_tape|slap_bracelet': 0.6805,
    'cassette_tape|spicy_strip': 0.5013,
    'cassette_tape|spinning_top': 0.9181,
    'cassette_tape|tiger_balm': 0.4864,
    'cassette_tape|tin_frog': 0.4806,
    'cassette_tape|umbrella_choc': 0.5663,
    'cassette_tape|water_rings': 0.6081,
    'cassette_tape|whistle_candy': 0.4513,
    'cassette_tape|yarn_ball': 0.6998,
    'cassette_tape|yo_yo': 0.8774,
    'crispy_noodle|dried_fish': 0.8909,
    'crispy_noodle|enamel_mug': 0.8109,
    'crispy_noodle|eraser_scented': 0.6025,
    'crispy_noodle|flashlight': 0.5425,
    'crispy_noodle|floral_water': 0.5724,
    'crispy_noodle|goose_boss': 0.8383,
    'crispy_noodle|haw_flakes': 0.6675,
    'crispy_noodle|lemon_soda': 0.7256,
    'crispy_noodle|marble_ball': 0.4474,
    'crispy_noodle|mini_tv': 0.5374,
    'crispy_noodle|mint_candy': 0.5980,
    'crispy_noodle|mosquito_coil': 0.5541,
    'crispy_noodle|orange_soda': 0.9084,
    'crispy_noodle|paper_cap_gun': 0.7353,
    'crispy_noodle|peach_candy': 0.7172,
    'crispy_noodle|plasticine_fig': 0.8880,
    'crispy_noodle|plum_flakes': 0.7464,
    'crispy_noodle|pop_candy': 0.5535,
    'crispy_noodle|rabbit_candy': 0.8487,
    'crispy_noodle|retro_radio': 0.5389,
    'crispy_noodle|shuttlecock': 0.5748,
    'crispy_noodle|slap_bracelet': 0.3450,
    'crispy_noodle|spicy_strip': 0.8070,
    'crispy_noodle|spinning_top': 0.4531,
    'crispy_noodle|tiger_balm': 0.5324,
    'crispy_noodle|tin_frog': 0.5192,
    'crispy_noodle|umbrella_choc': 0.7707,
    'crispy_noodle|water_rings': 0.3711,
    'crispy_noodle|whistle_candy': 0.7166,
    'crispy_noodle|yarn_ball': 0.4826,
    'crispy_noodle|yo_yo': 0.4005,
    'dried_fish|enamel_mug': 0.7519,
    'dried_fish|eraser_scented': 0.5698,
    'dried_fish|flashlight': 0.5612,
    'dried_fish|floral_water': 0.5481,
    'dried_fish|goose_boss': 0.8918,
    'dried_fish|haw_flakes': 0.7132,
    'dried_fish|lemon_soda': 0.7506,
    'dried_fish|marble_ball': 0.4900,
    'dried_fish|mini_tv': 0.5205,
    'dried_fish|mint_candy': 0.6302,
    'dried_fish|mosquito_coil': 0.5887,
    'dried_fish|orange_soda': 0.9452,
    'dried_fish|paper_cap_gun': 0.7915,
    'dried_fish|peach_candy': 0.6935,
    'dried_fish|plasticine_fig': 0.8829,
    'dried_fish|plum_flakes': 0.7530,
    'dried_fish|pop_candy': 0.5242,
    'dried_fish|rabbit_candy': 0.8859,
    'dried_fish|retro_radio': 0.5738,
    'dried_fish|shuttlecock': 0.5549,
    'dried_fish|slap_bracelet': 0.3774,
    'dried_fish|spicy_strip': 0.7790,
    'dried_fish|spinning_top': 0.5076,
    'dried_fish|tiger_balm': 0.5826,
    'dried_fish|tin_frog': 0.5646,
    'dried_fish|umbrella_choc': 0.7434,
    'dried_fish|water_rings': 0.3924,
    'dried_fish|whistle_candy': 0.7996,
    'dried_fish|yarn_ball': 0.5156,
    'dried_fish|yo_yo': 0.4517,
    'enamel_mug|eraser_scented': 0.6207,
    'enamel_mug|flashlight': 0.5568,
    'enamel_mug|floral_water': 0.5855,
    'enamel_mug|goose_boss': 0.8138,
    'enamel_mug|haw_flakes': 0.7601,
    'enamel_mug|lemon_soda': 0.6541,
    'enamel_mug|marble_ball': 0.4939,
    'enamel_mug|mini_tv': 0.6234,
    'enamel_mug|mint_candy': 0.6092,
    'enamel_mug|mosquito_coil': 0.5632,
    'enamel_mug|orange_soda': 0.7661,
    'enamel_mug|paper_cap_gun': 0.8698,
    'enamel_mug|peach_candy': 0.8127,
    'enamel_mug|plasticine_fig': 0.8001,
    'enamel_mug|plum_flakes': 0.9256,
    'enamel_mug|pop_candy': 0.6458,
    'enamel_mug|rabbit_candy': 0.7432,
    'enamel_mug|retro_radio': 0.5884,
    'enamel_mug|shuttlecock': 0.6482,
    'enamel_mug|slap_bracelet': 0.4170,
    'enamel_mug|spicy_strip': 0.9282,
    'enamel_mug|spinning_top': 0.5423,
    'enamel_mug|tiger_balm': 0.5579,
    'enamel_mug|tin_frog': 0.5446,
    'enamel_mug|umbrella_choc': 0.9491,
    'enamel_mug|water_rings': 0.3758,
    'enamel_mug|whistle_candy': 0.6540,
    'enamel_mug|yarn_ball': 0.5827,
    'enamel_mug|yo_yo': 0.4908,
    'eraser_scented|flashlight': 0.7720,
    'eraser_scented|floral_water': 0.8044,
    'eraser_scented|goose_boss': 0.5490,
    'eraser_scented|haw_flakes': 0.5432,
    'eraser_scented|lemon_soda': 0.6777,
    'eraser_scented|marble_ball': 0.7187,
    'eraser_scented|mini_tv': 0.4468,
    'eraser_scented|mint_candy': 0.7804,
    'eraser_scented|mosquito_coil': 0.7634,
    'eraser_scented|orange_soda': 0.5849,
    'eraser_scented|paper_cap_gun': 0.4922,
    'eraser_scented|peach_candy': 0.5816,
    'eraser_scented|plasticine_fig': 0.6507,
    'eraser_scented|plum_flakes': 0.5618,
    'eraser_scented|pop_candy': 0.4310,
    'eraser_scented|rabbit_candy': 0.7199,
    'eraser_scented|retro_radio': 0.4647,
    'eraser_scented|shuttlecock': 0.4264,
    'eraser_scented|slap_bracelet': 0.5560,
    'eraser_scented|spicy_strip': 0.5665,
    'eraser_scented|spinning_top': 0.3870,
    'eraser_scented|tiger_balm': 0.7559,
    'eraser_scented|tin_frog': 0.8877,
    'eraser_scented|umbrella_choc': 0.6162,
    'eraser_scented|water_rings': 0.5500,
    'eraser_scented|whistle_candy': 0.6412,
    'eraser_scented|yarn_ball': 0.3689,
    'eraser_scented|yo_yo': 0.4498,
    'flashlight|floral_water': 0.9284,
    'flashlight|goose_boss': 0.5552,
    'flashlight|haw_flakes': 0.5463,
    'flashlight|lemon_soda': 0.6603,
    'flashlight|marble_ball': 0.7712,
    'flashlight|mini_tv': 0.4181,
    'flashlight|mint_candy': 0.8077,
    'flashlight|mosquito_coil': 0.7831,
    'flashlight|orange_soda': 0.5301,
    'flashlight|paper_cap_gun': 0.4913,
    'flashlight|peach_candy': 0.5402,
    'flashlight|plasticine_fig': 0.6113,
    'flashlight|plum_flakes': 0.5517,
    'flashlight|pop_candy': 0.4096,
    'flashlight|rabbit_candy': 0.7332,
    'flashlight|retro_radio': 0.4832,
    'flashlight|shuttlecock': 0.4157,
    'flashlight|slap_bracelet': 0.6365,
    'flashlight|spicy_strip': 0.4887,
    'flashlight|spinning_top': 0.4309,
    'flashlight|tiger_balm': 0.9237,
    'flashlight|tin_frog': 0.8699,
    'flashlight|umbrella_choc': 0.5561,
    'flashlight|water_rings': 0.5633,
    'flashlight|whistle_candy': 0.6628,
    'flashlight|yarn_ball': 0.4025,
    'flashlight|yo_yo': 0.5115,
    'floral_water|goose_boss': 0.5706,
    'floral_water|haw_flakes': 0.5456,
    'floral_water|lemon_soda': 0.7069,
    'floral_water|marble_ball': 0.7669,
    'floral_water|mini_tv': 0.4288,
    'floral_water|mint_candy': 0.7689,
    'floral_water|mosquito_coil': 0.7961,
    'floral_water|orange_soda': 0.5903,
    'floral_water|paper_cap_gun': 0.5081,
    'floral_water|peach_candy': 0.5493,
    'floral_water|plasticine_fig': 0.6677,
    'floral_water|plum_flakes': 0.5696,
    'floral_water|pop_candy': 0.4157,
    'floral_water|rabbit_candy': 0.7001,
    'floral_water|retro_radio': 0.4565,
    'floral_water|shuttlecock': 0.4413,
    'floral_water|slap_bracelet': 0.5603,
    'floral_water|spicy_strip': 0.5293,
    'floral_water|spinning_top': 0.4134,
    'floral_water|tiger_balm': 0.9439,
    'floral_water|tin_frog': 0.8726,
    'floral_water|umbrella_choc': 0.6099,
    'floral_water|water_rings': 0.5494,
    'floral_water|whistle_candy': 0.6673,
    'floral_water|yarn_ball': 0.3845,
    'floral_water|yo_yo': 0.4914,
    'goose_boss|haw_flakes': 0.7857,
    'goose_boss|lemon_soda': 0.6881,
    'goose_boss|marble_ball': 0.5572,
    'goose_boss|mini_tv': 0.5534,
    'goose_boss|mint_candy': 0.6188,
    'goose_boss|mosquito_coil': 0.6308,
    'goose_boss|orange_soda': 0.8827,
    'goose_boss|paper_cap_gun': 0.8060,
    'goose_boss|peach_candy': 0.7125,
    'goose_boss|plasticine_fig': 0.9077,
    'goose_boss|plum_flakes': 0.8577,
    'goose_boss|pop_candy': 0.5545,
    'goose_boss|rabbit_candy': 0.8822,
    'goose_boss|retro_radio': 0.5829,
    'goose_boss|shuttlecock': 0.6241,
    'goose_boss|slap_bracelet': 0.4025,
    'goose_boss|spicy_strip': 0.7265,
    'goose_boss|spinning_top': 0.5970,
    'goose_boss|tiger_balm': 0.6182,
    'goose_boss|tin_frog': 0.6138,
    'goose_boss|umbrella_choc': 0.8327,
    'goose_boss|water_rings': 0.3107,
    'goose_boss|whistle_candy': 0.7719,
    'goose_boss|yarn_ball': 0.6173,
    'goose_boss|yo_yo': 0.5426,
    'haw_flakes|lemon_soda': 0.6117,
    'haw_flakes|marble_ball': 0.5424,
    'haw_flakes|mini_tv': 0.5755,
    'haw_flakes|mint_candy': 0.5729,
    'haw_flakes|mosquito_coil': 0.5840,
    'haw_flakes|orange_soda': 0.7032,
    'haw_flakes|paper_cap_gun': 0.7717,
    'haw_flakes|peach_candy': 0.9332,
    'haw_flakes|plasticine_fig': 0.7441,
    'haw_flakes|plum_flakes': 0.8270,
    'haw_flakes|pop_candy': 0.6028,
    'haw_flakes|rabbit_candy': 0.7005,
    'haw_flakes|retro_radio': 0.5812,
    'haw_flakes|shuttlecock': 0.6431,
    'haw_flakes|slap_bracelet': 0.4234,
    'haw_flakes|spicy_strip': 0.7036,
    'haw_flakes|spinning_top': 0.6146,
    'haw_flakes|tiger_balm': 0.6002,
    'haw_flakes|tin_frog': 0.5824,
    'haw_flakes|umbrella_choc': 0.7763,
    'haw_flakes|water_rings': 0.3186,
    'haw_flakes|whistle_candy': 0.6622,
    'haw_flakes|yarn_ball': 0.6616,
    'haw_flakes|yo_yo': 0.5632,
    'lemon_soda|marble_ball': 0.5993,
    'lemon_soda|mini_tv': 0.4433,
    'lemon_soda|mint_candy': 0.7021,
    'lemon_soda|mosquito_coil': 0.6857,
    'lemon_soda|orange_soda': 0.7997,
    'lemon_soda|paper_cap_gun': 0.6784,
    'lemon_soda|peach_candy': 0.6055,
    'lemon_soda|plasticine_fig': 0.7568,
    'lemon_soda|plum_flakes': 0.6409,
    'lemon_soda|pop_candy': 0.4412,
    'lemon_soda|rabbit_candy': 0.7780,
    'lemon_soda|retro_radio': 0.4693,
    'lemon_soda|shuttlecock': 0.4968,
    'lemon_soda|slap_bracelet': 0.4370,
    'lemon_soda|spicy_strip': 0.6966,
    'lemon_soda|spinning_top': 0.4121,
    'lemon_soda|tiger_balm': 0.6772,
    'lemon_soda|tin_frog': 0.6615,
    'lemon_soda|umbrella_choc': 0.6919,
    'lemon_soda|water_rings': 0.5094,
    'lemon_soda|whistle_candy': 0.9417,
    'lemon_soda|yarn_ball': 0.4078,
    'lemon_soda|yo_yo': 0.4669,
    'marble_ball|mini_tv': 0.4226,
    'marble_ball|mint_candy': 0.7294,
    'marble_ball|mosquito_coil': 0.7833,
    'marble_ball|orange_soda': 0.4827,
    'marble_ball|paper_cap_gun': 0.4898,
    'marble_ball|peach_candy': 0.4817,
    'marble_ball|plasticine_fig': 0.5535,
    'marble_ball|plum_flakes': 0.5409,
    'marble_ball|pop_candy': 0.4045,
    'marble_ball|rabbit_candy': 0.6421,
    'marble_ball|retro_radio': 0.4755,
    'marble_ball|shuttlecock': 0.4416,
    'marble_ball|slap_bracelet': 0.6564,
    'marble_ball|spicy_strip': 0.4194,
    'marble_ball|spinning_top': 0.5097,
    'marble_ball|tiger_balm': 0.7938,
    'marble_ball|tin_frog': 0.8081,
    'marble_ball|umbrella_choc': 0.5253,
    'marble_ball|water_rings': 0.5893,
    'marble_ball|whistle_candy': 0.6398,
    'marble_ball|yarn_ball': 0.4872,
    'marble_ball|yo_yo': 0.5826,
    'mini_tv|mint_candy': 0.3997,
    'mini_tv|mosquito_coil': 0.3788,
    'mini_tv|orange_soda': 0.5208,
    'mini_tv|paper_cap_gun': 0.5112,
    'mini_tv|peach_candy': 0.6514,
    'mini_tv|plasticine_fig': 0.5688,
    'mini_tv|plum_flakes': 0.5637,
    'mini_tv|pop_candy': 0.8316,
    'mini_tv|rabbit_candy': 0.4936,
    'mini_tv|retro_radio': 0.7749,
    'mini_tv|shuttlecock': 0.7552,
    'mini_tv|slap_bracelet': 0.6129,
    'mini_tv|spicy_strip': 0.5649,
    'mini_tv|spinning_top': 0.7674,
    'mini_tv|tiger_balm': 0.3955,
    'mini_tv|tin_frog': 0.3905,
    'mini_tv|umbrella_choc': 0.6075,
    'mini_tv|water_rings': 0.5827,
    'mini_tv|whistle_candy': 0.4011,
    'mini_tv|yarn_ball': 0.8783,
    'mini_tv|yo_yo': 0.7132,
    'mint_candy|mosquito_coil': 0.7953,
    'mint_candy|orange_soda': 0.5948,
    'mint_candy|paper_cap_gun': 0.5537,
    'mint_candy|peach_candy': 0.5548,
    'mint_candy|plasticine_fig': 0.6493,
    'mint_candy|plum_flakes': 0.6145,
    'mint_candy|pop_candy': 0.3944,
    'mint_candy|rabbit_candy': 0.7989,
    'mint_candy|retro_radio': 0.4744,
    'mint_candy|shuttlecock': 0.4322,
    'mint_candy|slap_bracelet': 0.5802,
    'mint_candy|spicy_strip': 0.5437,
    'mint_candy|spinning_top': 0.3952,
    'mint_candy|tiger_balm': 0.7736,
    'mint_candy|tin_frog': 0.7789,
    'mint_candy|umbrella_choc': 0.6126,
    'mint_candy|water_rings': 0.5151,
    'mint_candy|whistle_candy': 0.7203,
    'mint_candy|yarn_ball': 0.3864,
    'mint_candy|yo_yo': 0.4811,
    'mosquito_coil|orange_soda': 0.5780,
    'mosquito_coil|paper_cap_gun': 0.5704,
    'mosquito_coil|peach_candy': 0.5108,
    'mosquito_coil|plasticine_fig': 0.6362,
    'mosquito_coil|plum_flakes': 0.6280,
    'mosquito_coil|pop_candy': 0.3645,
    'mosquito_coil|rabbit_candy': 0.7363,
    'mosquito_coil|retro_radio': 0.4565,
    'mosquito_coil|shuttlecock': 0.4268,
    'mosquito_coil|slap_bracelet': 0.5673,
    'mosquito_coil|spicy_strip': 0.5062,
    'mosquito_coil|spinning_top': 0.4378,
    'mosquito_coil|tiger_balm': 0.8223,
    'mosquito_coil|tin_frog': 0.8293,
    'mosquito_coil|umbrella_choc': 0.6018,
    'mosquito_coil|water_rings': 0.4898,
    'mosquito_coil|whistle_candy': 0.7324,
    'mosquito_coil|yarn_ball': 0.4148,
    'mosquito_coil|yo_yo': 0.5155,
    'orange_soda|paper_cap_gun': 0.7786,
    'orange_soda|peach_candy': 0.6993,
    'orange_soda|plasticine_fig': 0.9186,
    'orange_soda|plum_flakes': 0.7429,
    'orange_soda|pop_candy': 0.5354,
    'orange_soda|rabbit_candy': 0.8486,
    'orange_soda|retro_radio': 0.5227,
    'orange_soda|shuttlecock': 0.5893,
    'orange_soda|slap_bracelet': 0.3318,
    'orange_soda|spicy_strip': 0.8008,
    'orange_soda|spinning_top': 0.4841,
    'orange_soda|tiger_balm': 0.5630,
    'orange_soda|tin_frog': 0.5506,
    'orange_soda|umbrella_choc': 0.7761,
    'orange_soda|water_rings': 0.3974,
    'orange_soda|whistle_candy': 0.7912,
    'orange_soda|yarn_ball': 0.5112,
    'orange_soda|yo_yo': 0.4280,
    'paper_cap_gun|peach_candy': 0.7029,
    'paper_cap_gun|plasticine_fig': 0.7152,
    'paper_cap_gun|plum_flakes': 0.9382,
    'paper_cap_gun|pop_candy': 0.5314,
    'paper_cap_gun|rabbit_candy': 0.6784,
    'paper_cap_gun|retro_radio': 0.5372,
    'paper_cap_gun|shuttlecock': 0.5905,
    'paper_cap_gun|slap_bracelet': 0.3635,
    'paper_cap_gun|spicy_strip': 0.9094,
    'paper_cap_gun|spinning_top': 0.5491,
    'paper_cap_gun|tiger_balm': 0.5588,
    'paper_cap_gun|tin_frog': 0.5461,
    'paper_cap_gun|umbrella_choc': 0.8798,
    'paper_cap_gun|water_rings': 0.3490,
    'paper_cap_gun|whistle_candy': 0.7555,
    'paper_cap_gun|yarn_ball': 0.5897,
    'paper_cap_gun|yo_yo': 0.4995,
    'peach_candy|plasticine_fig': 0.7416,
    'peach_candy|plum_flakes': 0.7531,
    'peach_candy|pop_candy': 0.6816,
    'peach_candy|rabbit_candy': 0.6854,
    'peach_candy|retro_radio': 0.5975,
    'peach_candy|shuttlecock': 0.6720,
    'peach_candy|slap_bracelet': 0.4354,
    'peach_candy|spicy_strip': 0.7510,
    'peach_candy|spinning_top': 0.5718,
    'peach_candy|tiger_balm': 0.5187,
    'peach_candy|tin_frog': 0.5145,
    'peach_candy|umbrella_choc': 0.7645,
    'peach_candy|water_rings': 0.3959,
    'peach_candy|whistle_candy': 0.5806,
    'peach_candy|yarn_ball': 0.6176,
    'peach_candy|yo_yo': 0.5236,
    'plasticine_fig|plum_flakes': 0.7748,
    'plasticine_fig|pop_candy': 0.5561,
    'plasticine_fig|rabbit_candy': 0.8946,
    'plasticine_fig|retro_radio': 0.5796,
    'plasticine_fig|shuttlecock': 0.6062,
    'plasticine_fig|slap_bracelet': 0.3841,
    'plasticine_fig|spicy_strip': 0.7387,
    'plasticine_fig|spinning_top': 0.5296,
    'plasticine_fig|tiger_balm': 0.6414,
    'plasticine_fig|tin_frog': 0.6262,
    'plasticine_fig|umbrella_choc': 0.8369,
    'plasticine_fig|water_rings': 0.3519,
    'plasticine_fig|whistle_candy': 0.7488,
    'plasticine_fig|yarn_ball': 0.5296,
    'plasticine_fig|yo_yo': 0.4712,
    'plum_flakes|pop_candy': 0.5840,
    'plum_flakes|rabbit_candy': 0.7352,
    'plum_flakes|retro_radio': 0.5892,
    'plum_flakes|shuttlecock': 0.6365,
    'plum_flakes|slap_bracelet': 0.4116,
    'plum_flakes|spicy_strip': 0.8725,
    'plum_flakes|spinning_top': 0.5999,
    'plum_flakes|tiger_balm': 0.6270,
    'plum_flakes|tin_frog': 0.6033,
    'plum_flakes|umbrella_choc': 0.9392,
    'plum_flakes|water_rings': 0.3068,
    'plum_flakes|whistle_candy': 0.7146,
    'plum_flakes|yarn_ball': 0.6374,
    'plum_flakes|yo_yo': 0.5462,
    'pop_candy|rabbit_candy': 0.4909,
    'pop_candy|retro_radio': 0.7282,
    'pop_candy|shuttlecock': 0.7565,
    'pop_candy|slap_bracelet': 0.6016,
    'pop_candy|spicy_strip': 0.5883,
    'pop_candy|spinning_top': 0.7454,
    'pop_candy|tiger_balm': 0.3733,
    'pop_candy|tin_frog': 0.3702,
    'pop_candy|umbrella_choc': 0.5998,
    'pop_candy|water_rings': 0.5727,
    'pop_candy|whistle_candy': 0.4036,
    'pop_candy|yarn_ball': 0.7886,
    'pop_candy|yo_yo': 0.7085,
    'rabbit_candy|retro_radio': 0.5446,
    'rabbit_candy|shuttlecock': 0.5434,
    'rabbit_candy|slap_bracelet': 0.5129,
    'rabbit_candy|spicy_strip': 0.6664,
    'rabbit_candy|spinning_top': 0.4758,
    'rabbit_candy|tiger_balm': 0.7124,
    'rabbit_candy|tin_frog': 0.7089,
    'rabbit_candy|umbrella_choc': 0.7397,
    'rabbit_candy|water_rings': 0.4322,
    'rabbit_candy|whistle_candy': 0.8164,
    'rabbit_candy|yarn_ball': 0.4850,
    'rabbit_candy|yo_yo': 0.5093,
    'retro_radio|shuttlecock': 0.7189,
    'retro_radio|slap_bracelet': 0.6244,
    'retro_radio|spicy_strip': 0.5399,
    'retro_radio|spinning_top': 0.7714,
    'retro_radio|tiger_balm': 0.4784,
    'retro_radio|tin_frog': 0.4639,
    'retro_radio|umbrella_choc': 0.6002,
    'retro_radio|water_rings': 0.5823,
    'retro_radio|whistle_candy': 0.4698,
    'retro_radio|yarn_ball': 0.6970,
    'retro_radio|yo_yo': 0.7215,
    'shuttlecock|slap_bracelet': 0.5721,
    'shuttlecock|spicy_strip': 0.5747,
    'shuttlecock|spinning_top': 0.7247,
    'shuttlecock|tiger_balm': 0.4229,
    'shuttlecock|tin_frog': 0.4241,
    'shuttlecock|umbrella_choc': 0.6443,
    'shuttlecock|water_rings': 0.5322,
    'shuttlecock|whistle_candy': 0.4665,
    'shuttlecock|yarn_ball': 0.7335,
    'shuttlecock|yo_yo': 0.6798,
    'slap_bracelet|spicy_strip': 0.3368,
    'slap_bracelet|spinning_top': 0.6410,
    'slap_bracelet|tiger_balm': 0.5709,
    'slap_bracelet|tin_frog': 0.5775,
    'slap_bracelet|umbrella_choc': 0.3971,
    'slap_bracelet|water_rings': 0.8895,
    'slap_bracelet|whistle_candy': 0.4459,
    'slap_bracelet|yarn_ball': 0.6127,
    'slap_bracelet|yo_yo': 0.7369,
    'spicy_strip|spinning_top': 0.4766,
    'spicy_strip|tiger_balm': 0.5066,
    'spicy_strip|tin_frog': 0.4753,
    'spicy_strip|umbrella_choc': 0.8863,
    'spicy_strip|water_rings': 0.4053,
    'spicy_strip|whistle_candy': 0.6872,
    'spicy_strip|yarn_ball': 0.5195,
    'spicy_strip|yo_yo': 0.4226,
    'spinning_top|tiger_balm': 0.4619,
    'spinning_top|tin_frog': 0.4542,
    'spinning_top|umbrella_choc': 0.5784,
    'spinning_top|water_rings': 0.5389,
    'spinning_top|whistle_candy': 0.4505,
    'spinning_top|yarn_ball': 0.8033,
    'spinning_top|yo_yo': 0.9438,
    'tiger_balm|tin_frog': 0.8961,
    'tiger_balm|umbrella_choc': 0.6049,
    'tiger_balm|water_rings': 0.4939,
    'tiger_balm|whistle_candy': 0.7100,
    'tiger_balm|yarn_ball': 0.4275,
    'tiger_balm|yo_yo': 0.5310,
    'tin_frog|umbrella_choc': 0.5813,
    'tin_frog|water_rings': 0.5048,
    'tin_frog|whistle_candy': 0.6977,
    'tin_frog|yarn_ball': 0.4186,
    'tin_frog|yo_yo': 0.5252,
    'umbrella_choc|water_rings': 0.3508,
    'umbrella_choc|whistle_candy': 0.6969,
    'umbrella_choc|yarn_ball': 0.5877,
    'umbrella_choc|yo_yo': 0.5135,
    'water_rings|whistle_candy': 0.4511,
    'water_rings|yarn_ball': 0.5062,
    'water_rings|yo_yo': 0.6351,
    'whistle_candy|yarn_ball': 0.4549,
    'whistle_candy|yo_yo': 0.4960,
    'yarn_ball|yo_yo': 0.7557
  };

  function pairKey(idA, idB) {
    return idA < idB ? (idA + '|' + idB) : (idB + '|' + idA);
  }

  function getVisualSimilarity(idA, idB) {
    if (idA === idB) return 1.0;
    var k = pairKey(idA, idB);
    if (typeof SIMILARITY_MATRIX[k] === 'number') {
      return SIMILARITY_MATRIX[k];
    }
    // 同形状基础视觉底噪相似度
    var shapeA = null;
    var shapeB = null;
    for (var i = 0; i < ITEM_CATALOG_META.length; i++) {
      if (ITEM_CATALOG_META[i].id === idA) shapeA = ITEM_CATALOG_META[i].shape;
      if (ITEM_CATALOG_META[i].id === idB) shapeB = ITEM_CATALOG_META[i].shape;
    }
    return shapeA && shapeA === shapeB ? 0.42 : 0.24;
  }

  // ==================== 3. 离线生成并审核的 24 位街坊顾客订单故事库 ====================
  var CUSTOMER_ORDERS = [
    {
      id: 'ord_01',
      customerName: '放学小虎',
      avatar: '👦',
      roleTag: '三年二班',
      themeId: 'school_shop',
      story: '刚考完数学测验，想买一包香脆干脆面再吹个草莓泡泡糖庆祝！',
      thankYou: '太香啦！明天放学还来照顾老板生意！',
      requests: [{ itemId: 'crispy_noodle', triplets: 1 }, { itemId: 'bubble_gum', triplets: 1 }],
      rewardCoins: 45,
      rewardVouchers: 0
    },
    {
      id: 'ord_02',
      customerName: '值日班长小婷',
      avatar: '👧',
      roleTag: '值日生',
      themeId: 'school_shop',
      story: '擦完黑板口好渴，帮我找一瓶冰橘子味汽水和一包醇香大奶糖。',
      thankYou: '汽水冒着气泡真解渴，大奶糖甜到心坎里！',
      requests: [{ itemId: 'orange_soda', triplets: 1 }, { itemId: 'rabbit_candy', triplets: 1 }],
      rewardCoins: 50,
      rewardVouchers: 0
    },
    {
      id: 'ord_03',
      customerName: '跳皮筋的小花',
      avatar: '🎀',
      roleTag: '胡同邻居',
      themeId: 'school_shop',
      story: '明天体育课要比赛踢毽子，顺便带盒水果香橡皮送给同桌！',
      thankYou: '这个花毽子羽毛真漂亮，橡皮香味也好清新！',
      requests: [{ itemId: 'shuttlecock', triplets: 1 }, { itemId: 'eraser_scented', triplets: 1 }],
      rewardCoins: 55,
      rewardVouchers: 1
    },
    {
      id: 'ord_04',
      customerName: '修表张大爷',
      avatar: '👴',
      roleTag: '巷口老铺',
      themeId: 'grandma_table',
      story: '晚上院子里乘凉蚊子多，拿盘螺旋老蚊香，再配瓶清凉花露水。',
      thankYou: '这下夜里乘凉踏实多了，老板手脚真麻利！',
      requests: [{ itemId: 'mosquito_coil', triplets: 1 }, { itemId: 'floral_water', triplets: 1 }],
      rewardCoins: 60,
      rewardVouchers: 0
    },
    {
      id: 'ord_05',
      customerName: '爱看戏的阿婆',
      avatar: '👵',
      roleTag: '四合院阿婆',
      themeId: 'grandma_table',
      story: '老怀旧搪瓷杯摔不坏，泡茶正合适，再抓两份酸甜山楂片助消化。',
      thankYou: '哎哟这搪瓷杯真喜庆，山楂片也地道！',
      requests: [{ itemId: 'enamel_mug', triplets: 1 }, { itemId: 'haw_flakes', triplets: 1 }],
      rewardCoins: 65,
      rewardVouchers: 0
    },
    {
      id: 'ord_06',
      customerName: '吉他少年阿泽',
      avatar: '🧑',
      roleTag: '高中部学长',
      themeId: 'grandma_table',
      story: '排练缺一盘复古双轮磁带录伴奏，再来份薄荷口哨糖润润嗓子。',
      thankYou: '音质杠杠的，口哨声都能当节拍器使！',
      requests: [{ itemId: 'cassette_tape', triplets: 1 }, { itemId: 'whistle_candy', triplets: 1 }],
      rewardCoins: 70,
      rewardVouchers: 1
    },
    {
      id: 'ord_07',
      customerName: '套圈小能手阿强',
      avatar: '🧢',
      roleTag: '夜市常客',
      themeId: 'night_market',
      story: '今晚要把摊上的发条铁皮蛙和炫彩溜溜球一并带回家！',
      thankYou: '哈哈，上紧发条蹦跶得真欢实！',
      requests: [{ itemId: 'tin_frog', triplets: 1 }, { itemId: 'yo_yo', triplets: 1 }],
      rewardCoins: 75,
      rewardVouchers: 0
    },
    {
      id: 'ord_08',
      customerName: '弹珠冠军豆豆',
      avatar: '🧒',
      roleTag: '巷尾孩王',
      themeId: 'night_market',
      story: '攒了一周零花钱，要赢一套彩色玻璃珠和一台水中套圈机！',
      thankYou: '玻璃珠亮晶晶的，这波稳稳称霸泥巴坑！',
      requests: [{ itemId: 'marble_ball', triplets: 1 }, { itemId: 'water_rings', triplets: 1 }],
      rewardCoins: 80,
      rewardVouchers: 0
    },
    {
      id: 'ord_09',
      customerName: '喂猫小姐姐林琳',
      avatar: '👩',
      roleTag: '美术生',
      themeId: 'cat_underbed',
      story: '巷口小橘猫老偷我画室的大红毛线团，给它买份香辣小鱼干换回来！',
      thankYou: '小橘猫闻见小鱼干立马乖乖交出毛线团啦！',
      requests: [{ itemId: 'yarn_ball', triplets: 1 }, { itemId: 'dried_fish', triplets: 1 }],
      rewardCoins: 85,
      rewardVouchers: 1
    },
    {
      id: 'ord_10',
      customerName: '写日记的小梅',
      avatar: '👧',
      roleTag: '文具控',
      themeId: 'school_shop',
      story: '新学期想要按键文具盒，顺便尝尝柠檬味汽水和噼啪跳跳糖。',
      thankYou: '按一下弹出削笔刀太酷了，柠檬汽水好清爽！',
      requests: [
        { itemId: 'auto_pencil_box', triplets: 1 },
        { itemId: 'lemon_soda', triplets: 1 },
        { itemId: 'pop_candy', triplets: 1 }
      ],
      rewardCoins: 105,
      rewardVouchers: 0
    },
    {
      id: 'ord_11',
      customerName: '护林员刘叔',
      avatar: '👨',
      roleTag: '夜班巡逻',
      themeId: 'grandma_table',
      story: '夜里巡院子需要老式手电筒，兜里再揣盒薄荷清凉油提神。',
      thankYou: '光线亮堂，清凉油一抹瞬间神清气爽！',
      requests: [{ itemId: 'flashlight', triplets: 1 }, { itemId: 'tiger_balm', triplets: 1 }],
      rewardCoins: 75,
      rewardVouchers: 0
    },
    {
      id: 'ord_12',
      customerName: '手工达人阿斌',
      avatar: '🧑',
      roleTag: '模型社长',
      themeId: 'night_market',
      story: '收集老物件做展柜：像素小掌机、木纹老陀螺和袖珍收音机各来一组！',
      thankYou: '全齐了！这三件摆在书架上太有年代感！',
      requests: [
        { itemId: 'brick_game', triplets: 1 },
        { itemId: 'spinning_top', triplets: 1 },
        { itemId: 'retro_radio', triplets: 1 }
      ],
      rewardCoins: 120,
      rewardVouchers: 1
    },
    {
      id: 'ord_13',
      customerName: '小吃货胖墩',
      avatar: '😋',
      roleTag: '隔壁班同学',
      themeId: 'school_shop',
      story: '课间十分钟补给包：香辣小辣条、酸甜萝卜丝和小伞巧克力！',
      thankYou: '一边舔萝卜丝一边啃辣条，神仙都不换！',
      requests: [
        { itemId: 'spicy_strip', triplets: 1 },
        { itemId: 'plasticine_fig', triplets: 1 },
        { itemId: 'umbrella_choc', triplets: 1 }
      ],
      rewardCoins: 115,
      rewardVouchers: 0
    },
    {
      id: 'ord_14',
      customerName: '赶集的李婶',
      avatar: '👩',
      roleTag: '镇上裁缝',
      themeId: 'grandma_table',
      story: '给孙子孙女带伴手礼：冰爽薄荷糖、水蜜桃软糖和话梅小圆片。',
      thankYou: '包装真严实，酸甜薄荷三种口味都齐全了！',
      requests: [
        { itemId: 'mint_candy', triplets: 1 },
        { itemId: 'peach_candy', triplets: 1 },
        { itemId: 'plum_flakes', triplets: 1 }
      ],
      rewardCoins: 125,
      rewardVouchers: 0
    },
    {
      id: 'ord_15',
      customerName: '庙会鼓手老陈',
      avatar: '🥁',
      roleTag: '民俗队长',
      themeId: 'night_market',
      story: '庙会开场要热闹，取一套节日红响炮、彩色啪啪圈和镇店招财鹅！',
      thankYou: '锣鼓一响招财鹅登场，好彩头稳稳拿捏！',
      requests: [
        { itemId: 'paper_cap_gun', triplets: 1 },
        { itemId: 'slap_bracelet', triplets: 1 },
        { itemId: 'goose_boss', triplets: 1 }
      ],
      rewardCoins: 140,
      rewardVouchers: 1
    },
    {
      id: 'ord_16',
      customerName: '修家电的王师傅',
      avatar: '🔧',
      roleTag: '无线电迷',
      themeId: 'grandma_table',
      story: '店里要修天线小彩电和袖珍收音机，顺道带两枚水果香橡皮擦焊点。',
      thankYou: '信号立马满格，雪花屏一点没有啦！',
      requests: [
        { itemId: 'mini_tv', triplets: 1 },
        { itemId: 'retro_radio', triplets: 1 },
        { itemId: 'eraser_scented', triplets: 1 }
      ],
      rewardCoins: 130,
      rewardVouchers: 0
    },
    {
      id: 'ord_17',
      customerName: '夏令营小队长',
      avatar: '🏕️',
      roleTag: '五年级',
      themeId: 'school_shop',
      story: '明天去郊游，准备橘子味汽水、柠檬味汽水外加老式手电筒！',
      thankYou: '两瓶汽水分着喝，晚上打手电筒讲故事去！',
      requests: [
        { itemId: 'orange_soda', triplets: 1 },
        { itemId: 'lemon_soda', triplets: 1 },
        { itemId: 'flashlight', triplets: 1 }
      ],
      rewardCoins: 135,
      rewardVouchers: 0
    },
    {
      id: 'ord_18',
      customerName: '糖画老周',
      avatar: '🍭',
      roleTag: '手艺人',
      themeId: 'night_market',
      story: '出摊顺道备些醇香大奶糖、冰爽薄荷糖和草莓泡泡糖逗小朋友开心。',
      thankYou: '甜丝丝的糖果摆一排，孩子们围着不肯走！',
      requests: [
        { itemId: 'rabbit_candy', triplets: 1 },
        { itemId: 'mint_candy', triplets: 1 },
        { itemId: 'bubble_gum', triplets: 1 }
      ],
      rewardCoins: 135,
      rewardVouchers: 1
    },
    {
      id: 'ord_19',
      customerName: '猫舍志愿者小雪',
      avatar: '🐱',
      roleTag: '爱猫邻居',
      themeId: 'cat_underbed',
      story: '给三只小奶猫置办玩具：五彩花毽子、大红毛线团和香辣小鱼干（我吃）。',
      thankYou: '哈哈，小猫扑毽子，我偷偷吃小鱼干！',
      requests: [
        { itemId: 'shuttlecock', triplets: 1 },
        { itemId: 'yarn_ball', triplets: 1 },
        { itemId: 'dried_fish', triplets: 1 }
      ],
      rewardCoins: 140,
      rewardVouchers: 0
    },
    {
      id: 'ord_20',
      customerName: '图书馆管理员林姨',
      avatar: '📚',
      roleTag: '文化站',
      themeId: 'grandma_table',
      story: '整理老档案找怀旧搪瓷杯、复古双轮磁带，外加话梅小圆片解乏。',
      thankYou: '闻着磁带和搪瓷杯的味道，仿佛回到二十年前！',
      requests: [
        { itemId: 'enamel_mug', triplets: 1 },
        { itemId: 'cassette_tape', triplets: 1 },
        { itemId: 'plum_flakes', triplets: 1 }
      ],
      rewardCoins: 145,
      rewardVouchers: 0
    },
    {
      id: 'ord_21',
      customerName: '暑假回乡的表弟',
      avatar: '🎒',
      roleTag: '串门亲戚',
      themeId: 'school_shop',
      story: '刚下火车直奔小卖部！点名要香脆干脆面、水蜜桃软糖和噼啪跳跳糖。',
      thankYou: '城里超市都买不到这种童年味道，太满足了！',
      requests: [
        { itemId: 'crispy_noodle', triplets: 1 },
        { itemId: 'peach_candy', triplets: 1 },
        { itemId: 'pop_candy', triplets: 1 }
      ],
      rewardCoins: 150,
      rewardVouchers: 1
    },
    {
      id: 'ord_22',
      customerName: '百货铺进货员老赵',
      avatar: '📦',
      roleTag: '老主顾',
      themeId: 'night_market',
      story: '乡亲们托我代买：木纹老陀螺、发条铁皮蛙和炫彩溜溜球，讲究全套！',
      thankYou: '每一样都锃亮好玩，回去孩子们得乐疯！',
      requests: [
        { itemId: 'spinning_top', triplets: 1 },
        { itemId: 'tin_frog', triplets: 1 },
        { itemId: 'yo_yo', triplets: 1 }
      ],
      rewardCoins: 155,
      rewardVouchers: 0
    },
    {
      id: 'ord_23',
      customerName: '夜市摄影师小陈',
      avatar: '📷',
      roleTag: '自由摄影',
      themeId: 'night_market',
      story: '想拍一组 90 年代静物大片，借天线小彩电、像素小掌机和镇店招财鹅！',
      thankYou: '构图绝佳！招财鹅往桌上一蹲就是主角！',
      requests: [
        { itemId: 'mini_tv', triplets: 1 },
        { itemId: 'brick_game', triplets: 1 },
        { itemId: 'goose_boss', triplets: 1 }
      ],
      rewardCoins: 165,
      rewardVouchers: 1
    },
    {
      id: 'ord_24',
      customerName: '小卖部回头客大合唱',
      avatar: '🎊',
      roleTag: '全街坊',
      themeId: 'cat_underbed',
      story: '月底街坊大聚会，备齐酸甜山楂片、话梅小圆片和醇香大奶糖招待大家！',
      thankYou: '整条胡同都飘着奶糖和山楂香，祝小卖部生意兴隆！',
      requests: [
        { itemId: 'haw_flakes', triplets: 1 },
        { itemId: 'plum_flakes', triplets: 1 },
        { itemId: 'rabbit_candy', triplets: 1 }
      ],
      rewardCoins: 180,
      rewardVouchers: 1
    }
  ];

  function getOrderById(orderId) {
    for (var i = 0; i < CUSTOMER_ORDERS.length; i++) {
      if (CUSTOMER_ORDERS[i].id === orderId) return CUSTOMER_ORDERS[i];
    }
    return CUSTOMER_ORDERS[0];
  }

  function getActiveOrders(completedIds) {
    var doneMap = {};
    var arr = Array.isArray(completedIds) ? completedIds : [];
    for (var i = 0; i < arr.length; i++) doneMap[arr[i]] = true;
    var pending = [];
    for (var j = 0; j < CUSTOMER_ORDERS.length; j++) {
      if (!doneMap[CUSTOMER_ORDERS[j].id]) {
        pending.push(CUSTOMER_ORDERS[j]);
      }
    }
    if (pending.length === 0) {
      // 全部 24 单完成后循环轮换 VIP 复购单
      var offset = arr.length % CUSTOMER_ORDERS.length;
      for (var k = 0; k < 3; k++) {
        pending.push(CUSTOMER_ORDERS[(offset + k) % CUSTOMER_ORDERS.length]);
      }
    }
    return pending.slice(0, 3);
  }

  function pickPrimaryOrder(completedIds, themeId) {
    var active = getActiveOrders(completedIds);
    for (var i = 0; i < active.length; i++) {
      if (active[i].themeId === themeId) return active[i];
    }
    return active[0];
  }

  // ==================== 4. 多因子渐进难度曲线（不限 4 关后停滞） ====================
  function getLevelConfig(levelNum) {
    var lv = Math.max(1, parseInt(levelNum, 10) || 1);

    // 每 5 关出现一次小爽关回调（Lv5, Lv10, Lv15... 略放松节奏，总体保持向上爬坡）
    var relief = (lv >= 5 && lv % 5 === 0) ? 1 : 0;

    var triplets, uniqueKinds, distractorPairs, stackDepth, timeLimitSec;
    if (lv === 1) {
      triplets = 6;
      uniqueKinds = 6;
      distractorPairs = 0;
      stackDepth = 2.0;
      timeLimitSec = 32;
    } else if (lv === 2) {
      triplets = 12;
      uniqueKinds = 9;
      distractorPairs = 1;
      stackDepth = 2.8;
      timeLimitSec = 58;
    } else if (lv === 3) {
      triplets = 16;
      uniqueKinds = 12;
      distractorPairs = 1;
      stackDepth = 3.3;
      timeLimitSec = 79;
    } else if (lv === 4) {
      triplets = 20;
      uniqueKinds = 14;
      distractorPairs = 2;
      stackDepth = 3.8;
      timeLimitSec = 104;
    } else {
      // Lv.5+ 连续变化：物品组数、种类、相似干扰对、堆叠深度与限时共同控制
      var step = lv - 4;
      triplets = Math.min(46, 20 + Math.round(step * 2.15) - relief);
      uniqueKinds = Math.min(34, 14 + Math.floor(step * 1.35));
      uniqueKinds = Math.min(uniqueKinds, triplets);
      distractorPairs = Math.min(6, 2 + Math.floor(step / 2));
      stackDepth = Math.min(7.2, Number((3.8 + step * 0.24).toFixed(2)));

      // 基于视觉搜索与操作时间校准后的动态计时公式
      var perTriplet = step <= 6
        ? (3.12 - step * 0.025)
        : (3.22 + Math.min(0.65, (step - 7) * 0.13));
      var rawBudget = Math.round(
        triplets * perTriplet +
        uniqueKinds * 0.85 +
        distractorPairs * 2.8 +
        stackDepth * 2.8 +
        relief * 4
      );
      timeLimitSec = Math.max(92, Math.min(250, rawBudget));
    }

    var totalItems = triplets * 3;
    var label;
    if (lv === 1) label = '第 1 关 · 街坊热身 (' + totalItems + '件)';
    else if (lv <= 3) label = '第 ' + lv + ' 关 · 货架渐深 (' + totalItems + '件/' + uniqueKinds + '类)';
    else if (relief) label = '第 ' + lv + ' 关 · 旺铺爽关 (' + totalItems + '件/' + uniqueKinds + '类)';
    else label = '第 ' + lv + ' 关 · 寻宝挑战 (' + totalItems + '件/' + uniqueKinds + '类)';

    return {
      level: lv,
      triplets: triplets,
      totalItems: totalItems,
      uniqueKinds: uniqueKinds,
      distractorPairs: distractorPairs,
      stackDepth: stackDepth,
      layers: Math.round(stackDepth),
      timeLimitSec: timeLimitSec,
      maxFreeShakes: DEFAULT_FREE_SHAKES,
      maxStagingSlots: MAX_STAGING_SLOTS,
      boosterLimits: {
        moveOut: BOOSTER_LIMITS.moveOut,
        autoMatch: BOOSTER_LIMITS.autoMatch,
        superToss: BOOSTER_LIMITS.superToss,
        revive: BOOSTER_LIMITS.revive
      },
      label: label
    };
  }

  // ==================== 5. 严格 3 的倍数校验（发现异常直接抛错，绝不静默补件） ====================
  function assertMultiplesOfThreeStrict(allItems) {
    if (!Array.isArray(allItems)) {
      throw new Error('LEVEL_INTEGRITY_ERROR: allItems must be an array');
    }
    var counts = {};
    for (var i = 0; i < allItems.length; i++) {
      var entry = allItems[i];
      var id = typeof entry === 'string' ? entry : (entry && entry.id);
      if (!id) {
        throw new Error('LEVEL_INTEGRITY_ERROR: missing item id at index ' + i);
      }
      counts[id] = (counts[id] || 0) + 1;
    }
    var bad = [];
    var keys = Object.keys(counts);
    for (var k = 0; k < keys.length; k++) {
      if (counts[keys[k]] % 3 !== 0) {
        bad.push(keys[k] + '=' + counts[keys[k]]);
      }
    }
    if (bad.length > 0) {
      throw new Error('LEVEL_INTEGRITY_ERROR: item counts not multiples of 3 -> ' + bad.join(', '));
    }
    if (allItems.length % 3 !== 0) {
      throw new Error('LEVEL_INTEGRITY_ERROR: total count ' + allItems.length + ' is not divisible by 3');
    }
    return counts;
  }

  // ==================== 6. 遮挡关系图计算 ====================
  function computeOcclusionGraph(pileItems) {
    var len = pileItems.length;
    var buriedCount = 0;
    for (var i = 0; i < len; i++) {
      var cur = pileItems[i];
      var cover = 0;
      var coveredBy = [];
      for (var j = i + 1; j < len; j++) {
        var upper = pileItems[j];
        var dx = upper.x - cur.x;
        var dy = upper.y - cur.y;
        var sumR = (cur.r + upper.r) * 0.76;
        var d2 = dx * dx + dy * dy;
        if (d2 < sumR * sumR) {
          var d = Math.sqrt(d2);
          var contrib = (1 - d / sumR) * 1.15;
          cover += contrib;
          coveredBy.push(upper.uid);
        }
      }
      cur.coveredBy = coveredBy;
      cur.coverAmount = Number(cover.toFixed(3));
      cur.buryDepth = coveredBy.length;
      cur.isBuried = cover >= 0.62;
      if (cur.isBuried) buriedCount++;
    }
    return {
      total: len,
      buriedCount: buriedCount,
      visibleCount: len - buriedCount
    };
  }

  // ==================== 7. 确定性、有界颠筐/摇晃模拟 ====================
  function simulateDeterministicShake(pileItems, basketCx, basketCy, basketR, levelSeed, shakeSeq, isSuper) {
    if (!pileItems || pileItems.length === 0) {
      return { flippedCount: 0, buriedBefore: 0, buriedAfter: 0, deterministicSeed: String(levelSeed) };
    }
    var rng = deriveShakeRng(levelSeed, shakeSeq);
    var preStats = computeOcclusionGraph(pileItems);

    var bosses = [];
    var normals = [];
    for (var i = 0; i < pileItems.length; i++) {
      if (pileItems[i].isBoss && pileItems.length > 18 && !isSuper) {
        bosses.push(pileItems[i]);
      } else {
        normals.push(pileItems[i]);
      }
    }

    // 有界反转与局部窗口交换：将底层物件翻至中上层，随机窗口严格受限于 [0, swapWindow]
    normals.reverse();
    var swapWindow = isSuper ? 4 : 3;
    for (var k = 0; k < normals.length; k++) {
      var target = Math.min(normals.length - 1, k + Math.floor(rng() * swapWindow));
      var tmp = normals[k];
      normals[k] = normals[target];
      normals[target] = tmp;
    }

    var merged = bosses.concat(normals);
    var flippedCount = 0;

    for (var idx = 0; idx < merged.length; idx++) {
      var it = merged[idx];
      var wasBuried = !!it.isBuried;
      it.depthOrder = idx;
      var maxDist = Math.max(12, basketR - it.r * 1.06);

      if (isSuper) {
        // 强力颠筐：确定性黄金角散布 + 有界位置与初速度
        var ang = idx * 2.39996 + (rng() - 0.5) * 0.65;
        var rad = Math.sqrt((idx + 0.5) / merged.length) * maxDist * 0.9;
        var goalX = basketCx + Math.cos(ang) * rad;
        var goalY = basketCy + Math.sin(ang) * rad;
        it.vx = Math.max(-420, Math.min(420, (goalX - it.x) * 3.8 + (rng() - 0.5) * 140));
        it.vy = Math.max(-420, Math.min(420, (goalY - it.y) * 3.8 + (rng() - 0.5) * 140));
        it.vz = 400 + rng() * 220;
        it.vAngle = (rng() - 0.5) * 7.5;
        // 离线校验可直接将坐标推进至稳态有界范围
        it.x = goalX;
        it.y = goalY;
      } else {
        // 轻颠筐：有界位移，严格约束在圆筐内
        var pushAng = rng() * Math.PI * 2;
        var spd = 135 + rng() * 175;
        var stepDx = Math.cos(pushAng) * Math.min(28, it.r * 0.95);
        var stepDy = Math.sin(pushAng) * Math.min(28, it.r * 0.95);
        it.vx = Math.max(-320, Math.min(320, (it.vx || 0) + Math.cos(pushAng) * spd));
        it.vy = Math.max(-320, Math.min(320, (it.vy || 0) + Math.sin(pushAng) * spd));
        it.vz = 250 + rng() * 180;
        it.vAngle = (rng() - 0.5) * 5.5;

        var nx = it.x + stepDx;
        var ny = it.y + stepDy;
        var cdx = nx - basketCx;
        var cdy = ny - basketCy;
        var cDist = Math.sqrt(cdx * cdx + cdy * cdy);
        if (cDist > maxDist && cDist > 0.001) {
          nx = basketCx + (cdx / cDist) * maxDist;
          ny = basketCy + (cdy / cDist) * maxDist;
        }
        it.x = nx;
        it.y = ny;
      }

      if (wasBuried && idx >= Math.floor(merged.length * 0.45)) {
        flippedCount++;
      }
    }

    pileItems.length = 0;
    for (var m = 0; m < merged.length; m++) {
      pileItems.push(merged[m]);
    }
    var postStats = computeOcclusionGraph(pileItems);

    return {
      flippedCount: flippedCount,
      buriedBefore: preStats.buriedCount,
      buriedAfter: postStats.buriedCount,
      deterministicSeed: String(levelSeed) + '#shake#' + String(shakeSeq)
    };
  }

  // 建模手指拨动：将局部上层遮挡物推开，暴露被压住的目标或最密集区
  function simulateFingerStir(pileItems, targetX, targetY, basketCx, basketCy, basketR, rng) {
    var stirR = Math.max(54, basketR * 0.4);
    var stirR2 = stirR * stirR;
    var moved = 0;
    for (var i = 0; i < pileItems.length; i++) {
      var it = pileItems[i];
      var dx = it.x - targetX;
      var dy = it.y - targetY;
      var d2 = dx * dx + dy * dy;
      if (d2 < stirR2) {
        var d = Math.max(6, Math.sqrt(d2));
        var falloff = 1 - d / stirR;
        var layerFactor = it.isBuried ? 0.28 : 1.05;
        var push = (26 + rng() * 14) * falloff * layerFactor;
        var nx = it.x + (dx / d) * push + (rng() - 0.5) * 8;
        var ny = it.y + (dy / d) * push + (rng() - 0.5) * 8;
        var maxR = Math.max(10, basketR - it.r * 0.96);
        var cdx = nx - basketCx;
        var cdy = ny - basketCy;
        var cDist = Math.sqrt(cdx * cdx + cdy * cdy);
        if (cDist > maxR && cDist > 0.001) {
          nx = basketCx + (cdx / cDist) * maxR;
          ny = basketCy + (cdy / cDist) * maxR;
        }
        it.x = nx;
        it.y = ny;
        moved++;
      }
    }
    computeOcclusionGraph(pileItems);
    return moved;
  }

  // ==================== 8. 公平性校验（无道具限时可解且留余量 + 无必败死局 + 摇晃有界可复现） ====================
  function clonePileForSim(items) {
    var copy = [];
    for (var i = 0; i < items.length; i++) {
      var src = items[i];
      copy.push({
        uid: src.uid,
        id: src.id,
        isBoss: !!src.isBoss,
        x: src.x,
        y: src.y,
        vx: 0,
        vy: 0,
        vz: 0,
        r: src.r,
        depthOrder: src.depthOrder,
        angle: src.angle || 0,
        vAngle: 0,
        isBuried: !!src.isBuried,
        coverAmount: src.coverAmount || 0,
        buryDepth: src.buryDepth || 0
      });
    }
    return copy;
  }

  function pickOptimalMoveFromVisible(visibleItems, slotCounts, slotLen, allPileItems) {
    var visibleCounts = {};
    for (var v = 0; v < visibleItems.length; v++) {
      var vid = visibleItems[v].id;
      visibleCounts[vid] = (visibleCounts[vid] || 0) + 1;
    }

    // 统计哪些可见物体正好压着当前槽位里已有的同伴
    var unburiesUseful = {};
    if (allPileItems && allPileItems.length) {
      for (var p = 0; p < allPileItems.length; p++) {
        var buried = allPileItems[p];
        if (!buried.isBuried || !(slotCounts[buried.id] > 0)) continue;
        var blockers = buried.coveredBy || [];
        for (var b = 0; b < blockers.length; b++) {
          unburiesUseful[blockers[b]] = (unburiesUseful[blockers[b]] || 0) + slotCounts[buried.id];
        }
      }
    }

    var bestIdx = -1;
    var bestScore = -1e9;
    for (var i = 0; i < visibleItems.length; i++) {
      var it = visibleItems[i];
      var inSlot = slotCounts[it.id] || 0;
      var visCnt = visibleCounts[it.id] || 0;

      // 槽位已有 6 格时，只允许立刻能消掉的三连
      if (slotLen >= 6 && inSlot !== 2) continue;
      // 槽位已有 5 格时，尽量避免拿取无法立刻继续配对的孤立物导致死锁
      if (slotLen >= 5 && inSlot === 0 && visCnt < 2) continue;

      var score = 0;
      if (inSlot === 2) score += 1200;
      else if (inSlot === 1 && visCnt >= 2) score += 700;
      else if (inSlot === 0 && visCnt >= 3 && slotLen <= 4) score += 520;
      else if (inSlot === 1) score += 320;
      else if (visCnt >= 2 && slotLen <= 5) score += 180;
      else if (slotLen <= 3) score += 60;
      else if (slotLen <= 4) score += 20;
      else continue;

      score += (unburiesUseful[it.uid] || 0) * 45;
      score += it.depthOrder * 0.4;
      if (!it.isBoss) score += 10;

      if (score > bestScore) {
        bestScore = score;
        bestIdx = i;
      }
    }
    return bestIdx;
  }

  function findBestStirTarget(pile, slotCounts) {
    if (!pile || !pile.length) return null;
    // 1. 优先拨开盖住槽位中已有2张或1张物品的遮挡区
    var bestBuried = null;
    var bestWeight = -1;
    for (var i = 0; i < pile.length; i++) {
      var it = pile[i];
      if (!it.isBuried) continue;
      var cnt = slotCounts[it.id] || 0;
      var w = cnt * 100 + (it.coverAmount || 0) * 10;
      if (w > bestWeight) {
        bestWeight = w;
        bestBuried = it;
      }
    }
    return bestBuried || pile[pile.length - 1];
  }

  function verifyLevelFairness(levelData) {
    var config = levelData.config;
    var basketCx = levelData.basketCx || 180;
    var basketCy = levelData.basketCy || 190;
    var basketR = levelData.basketR || 150;
    var levelSeed = levelData.seed;

    // 1. 严格 3 倍数校验
    assertMultiplesOfThreeStrict(levelData.items);

    // 2. 摇晃确定性与有界性校验（连续两次对同一起点调用必须字节级一致）
    var probeA = clonePileForSim(levelData.items);
    var probeB = clonePileForSim(levelData.items);
    simulateDeterministicShake(probeA, basketCx, basketCy, basketR, levelSeed, 1, false);
    simulateDeterministicShake(probeB, basketCx, basketCy, basketR, levelSeed, 1, false);
    var shakeDeterministic = true;
    var shakeBounded = true;
    for (var p = 0; p < probeA.length; p++) {
      if (
        Math.abs(probeA[p].x - probeB[p].x) > 1e-6 ||
        Math.abs(probeA[p].y - probeB[p].y) > 1e-6 ||
        probeA[p].depthOrder !== probeB[p].depthOrder
      ) {
        shakeDeterministic = false;
        break;
      }
      var distFromCenter = Math.hypot(probeA[p].x - basketCx, probeA[p].y - basketCy);
      if (distFromCenter > basketR - probeA[p].r * 0.85 + 2) {
        shakeBounded = false;
        break;
      }
    }

    // 3. 无道具确定性求解器：建模精准拨开与有限摇晃耗时
    var pile = clonePileForSim(levelData.items);
    computeOcclusionGraph(pile);
    var rng = createRng(hashSeed(levelSeed + '#fairness-solver'));
    var slot = [];
    var shakesUsed = 0;
    var stirsUsed = 0;
    var consecutiveStirs = 0;
    var totalCostSec = 0;
    var deadlockHit = false;
    var maxSteps = pile.length * 6 + 40;
    var steps = 0;

    while (pile.length > 0 && steps < maxSteps) {
      steps++;
      computeOcclusionGraph(pile);

      var slotCounts = {};
      for (var s = 0; s < slot.length; s++) {
        slotCounts[slot[s]] = (slotCounts[slot[s]] || 0) + 1;
      }

      var visible = [];
      for (var i = 0; i < pile.length; i++) {
        if (!pile[i].isBuried) visible.push(pile[i]);
      }

      var chosenIdx = pickOptimalMoveFromVisible(visible, slotCounts, slot.length, pile);
      if (chosenIdx !== -1) {
        consecutiveStirs = 0;
        var picked = visible[chosenIdx];
        var pileIdx = pile.indexOf(picked);
        pile.splice(pileIdx, 1);

        // 单次寻找 + 点击耗时（随可见物密度与干扰对微增）
        var pickCost = 0.56 + Math.min(0.65, visible.length * 0.012) + (config.distractorPairs * 0.035);
        totalCostSec += pickCost;

        slot.push(picked.id);
        var nextCnt = (slotCounts[picked.id] || 0) + 1;
        if (nextCnt >= 3) {
          var removed = 0;
          var nextSlot = [];
          for (var r = 0; r < slot.length; r++) {
            if (slot[r] === picked.id && removed < 3) removed++;
            else nextSlot.push(slot[r]);
          }
          slot = nextSlot;
        }
        if (slot.length >= 7) {
          deadlockHit = true;
          break;
        }
        continue;
      }

      // 暂无安全可见可点物 -> 最多连续拨开 3 次瞄准被压目标区，仍不通则触发 1 次限次颠筐
      if (consecutiveStirs < 3 && stirsUsed < pile.length * 1.5) {
        var targetItem = findBestStirTarget(pile, slotCounts);
        if (targetItem) {
          simulateFingerStir(pile, targetItem.x, targetItem.y, basketCx, basketCy, basketR, rng);
          stirsUsed++;
          consecutiveStirs++;
          totalCostSec += 0.95;
          continue;
        }
      }

      if (shakesUsed < config.maxFreeShakes) {
        shakesUsed++;
        consecutiveStirs = 0;
        simulateDeterministicShake(pile, basketCx, basketCy, basketR, levelSeed, shakesUsed, false);
        totalCostSec += 1.55;
        continue;
      }

      // 若颠筐用尽，允许兜底放宽拿一个可见单品（若槽<6），避免虚假判死
      if (slot.length < 6 && visible.length > 0) {
        var fallbackItem = visible[visible.length - 1];
        pile.splice(pile.indexOf(fallbackItem), 1);
        slot.push(fallbackItem.id);
        consecutiveStirs = 0;
        totalCostSec += 0.85;
        continue;
      }

      deadlockHit = true;
      break;
    }

    var solvedNoBoosters = (pile.length === 0 && slot.length === 0 && !deadlockHit);
    var hasTimeMargin = totalCostSec <= config.timeLimitSec * 0.85;
    var passed = solvedNoBoosters && hasTimeMargin && !deadlockHit && shakeDeterministic && shakeBounded;

    return {
      passed: passed,
      solvedNoBoosters: solvedNoBoosters,
      deadlockHit: deadlockHit,
      hasTimeMargin: hasTimeMargin,
      shakeDeterministic: shakeDeterministic,
      shakeBounded: shakeBounded,
      solverTimeSec: Number(totalCostSec.toFixed(2)),
      timeLimitSec: config.timeLimitSec,
      marginRatio: Number((1 - totalCostSec / config.timeLimitSec).toFixed(3)),
      stirsUsed: stirsUsed,
      shakesUsed: shakesUsed
    };
  }

  // ==================== 9. 种子关卡生成器（含订单注入 + 干扰对控制 + 自动公平性复检） ====================
  function buildRawSeededLevel(opts, seedStr) {
    var lv = Math.max(1, parseInt(opts.levelNum, 10) || 1);
    var config = getLevelConfig(lv);
    var rng = createRng(hashSeed(seedStr));
    var basketCx = opts.basketCx || 180;
    var basketCy = opts.basketCy || 190;
    var basketR = opts.basketR || 150;

    var allItemIds = [];
    for (var i = 0; i < ITEM_CATALOG_META.length; i++) {
      allItemIds.push(ITEM_CATALOG_META[i].id);
    }

    var chosenUnique = ['goose_boss'];
    var usedSet = { goose_boss: true };

    // 1. 优先注入当前顾客订单需要的物品，让经营与消除直接闭环
    var orderIds = Array.isArray(opts.orderItemIds) ? opts.orderItemIds : [];
    for (var oi = 0; oi < orderIds.length && chosenUnique.length < config.uniqueKinds; oi++) {
      var oid = orderIds[oi];
      if (oid && !usedSet[oid]) {
        chosenUnique.push(oid);
        usedSet[oid] = true;
      }
    }

    // 2. 注入受控数量的视觉相似干扰对
    var pairPool = DISTRACTOR_PAIR_DEFS.slice();
    for (var ps = pairPool.length - 1; ps > 0; ps--) {
      var pSwap = Math.floor(rng() * (ps + 1));
      var tmpP = pairPool[ps];
      pairPool[ps] = pairPool[pSwap];
      pairPool[pSwap] = tmpP;
    }

    var injectedPairs = 0;
    for (var dp = 0; dp < pairPool.length && injectedPairs < config.distractorPairs; dp++) {
      var idA = pairPool[dp][0];
      var idB = pairPool[dp][1];
      var needAdd = (usedSet[idA] ? 0 : 1) + (usedSet[idB] ? 0 : 1);
      if (chosenUnique.length + needAdd <= config.uniqueKinds) {
        if (!usedSet[idA]) {
          chosenUnique.push(idA);
          usedSet[idA] = true;
        }
        if (!usedSet[idB]) {
          chosenUnique.push(idB);
          usedSet[idB] = true;
        }
        injectedPairs++;
      }
    }

    // 3. 优先当前主题核心物品，再从 36 种物品池按确定性洗牌补足 uniqueKinds
    var corePool = Array.isArray(opts.themeCoreItems) ? opts.themeCoreItems.slice() : allItemIds.slice();
    for (var cs = corePool.length - 1; cs > 0; cs--) {
      var cSwap = Math.floor(rng() * (cs + 1));
      var tmpC = corePool[cs];
      corePool[cs] = corePool[cSwap];
      corePool[cSwap] = tmpC;
    }
    for (var ci = 0; ci < corePool.length && chosenUnique.length < config.uniqueKinds; ci++) {
      var cid = corePool[ci];
      if (!usedSet[cid]) {
        chosenUnique.push(cid);
        usedSet[cid] = true;
      }
    }

    var fullPool = allItemIds.slice();
    for (var fs = fullPool.length - 1; fs > 0; fs--) {
      var fSwap = Math.floor(rng() * (fs + 1));
      var tmpF = fullPool[fs];
      fullPool[fs] = fullPool[fSwap];
      fullPool[fSwap] = tmpF;
    }
    for (var fi = 0; fi < fullPool.length && chosenUnique.length < config.uniqueKinds; fi++) {
      var fid = fullPool[fi];
      if (!usedSet[fid]) {
        chosenUnique.push(fid);
        usedSet[fid] = true;
      }
    }

    // 4. 将组数严格按 triplets 展开（保证每种物品数量严格是 3 的倍数）
    var tripletTypes = chosenUnique.slice();
    var extraIdx = 1;
    while (tripletTypes.length < config.triplets) {
      var repeatId = chosenUnique[extraIdx % chosenUnique.length];
      if (repeatId === 'goose_boss' && chosenUnique.length > 1) {
        repeatId = chosenUnique[1];
      }
      tripletTypes.push(repeatId);
      extraIdx++;
    }

    var bossIds = [];
    var regularIds = [];
    for (var g = 0; g < tripletTypes.length; g++) {
      var tid = tripletTypes[g];
      if (tid === 'goose_boss') {
        bossIds.push(tid, tid, tid);
      } else {
        regularIds.push(tid, tid, tid);
      }
    }

    // 确定性洗牌普通物件层次
    for (var m = regularIds.length - 1; m > 0; m--) {
      var sw = Math.floor(rng() * (m + 1));
      var tv = regularIds[m];
      regularIds[m] = regularIds[sw];
      regularIds[sw] = tv;
    }

    var allOrderedIds = bossIds.concat(regularIds);
    var baseR = lv === 1
      ? Math.min(basketR * 0.255, 36)
      : Math.min(basketR * (0.195 - Math.min(0.025, lv * 0.002)), 27.5);

    var created = [];
    var uidCounter = 1;
    // 堆叠紧密度随 stackDepth 控制：高层更集中于中部，制造真实翻找感而不至于全部死叠
    var centerCompact = Math.max(0.68, 0.96 - (config.stackDepth - 2) * 0.045);

    for (var n = 0; n < allOrderedIds.length; n++) {
      var itemId = allOrderedIds[n];
      var isBoss = itemId === 'goose_boss';
      var itemR = isBoss ? baseR * 1.12 : baseR;
      var layerProg = n / Math.max(1, allOrderedIds.length - 1);

      var posX, posY;
      if (isBoss) {
        var bossAng = (Math.PI * 2 * n) / 3 - Math.PI / 2 + (rng() - 0.5) * 0.35;
        var bossDist = basketR * (lv === 1 ? 0.34 : 0.30);
        posX = basketCx + Math.cos(bossAng) * bossDist;
        posY = basketCy + Math.sin(bossAng) * bossDist;
      } else {
        var maxSpread = Math.max(18, basketR - itemR * 1.05);
        var layerShrink = (1 - layerProg * 0.14) * centerCompact + (1 - centerCompact) * 0.72;
        var dist = Math.sqrt((n + 0.5) / allOrderedIds.length) * maxSpread * layerShrink;
        var goldenAng = n * 2.39996 + (rng() - 0.5) * 0.55;
        if (rng() < 0.45) {
          dist = Math.sqrt(rng()) * maxSpread * layerShrink;
        }
        posX = basketCx + Math.cos(goldenAng) * dist;
        posY = basketCy + Math.sin(goldenAng) * dist;
      }

      created.push({
        uid: uidCounter++,
        id: itemId,
        isBoss: isBoss,
        x: posX,
        y: posY,
        vx: 0,
        vy: 0,
        r: itemR,
        depthOrder: n,
        hopZ: 28 + layerProg * 72,
        vz: 0,
        angle: (rng() - 0.5) * 0.42,
        vAngle: (rng() - 0.5) * 1.1,
        isBuried: false,
        coverAmount: 0,
        buryDepth: 0,
        coveredBy: [],
        pressScale: 1,
        wiggleTimer: 0
      });
    }

    computeOcclusionGraph(created);
    assertMultiplesOfThreeStrict(created);

    return {
      seed: seedStr,
      config: config,
      basketCx: basketCx,
      basketCy: basketCy,
      basketR: basketR,
      injectedDistractorPairs: injectedPairs,
      items: created
    };
  }

  function generateVerifiedLevel(opts) {
    var options = opts || {};
    var lv = Math.max(1, parseInt(options.levelNum, 10) || 1);
    var themeId = options.themeId || 'school_shop';
    var baseVariant = parseInt(options.seedVariant, 10) || 0;

    var lastData = null;
    var lastReport = null;
    for (var attempt = 0; attempt < 16; attempt++) {
      var seedStr = makeLevelSeed(lv, themeId, baseVariant + attempt);
      var candidate = buildRawSeededLevel(options, seedStr);
      var report = verifyLevelFairness(candidate);
      lastData = candidate;
      lastReport = report;
      if (report.passed) {
        return {
          seed: candidate.seed,
          config: candidate.config,
          items: candidate.items,
          injectedDistractorPairs: candidate.injectedDistractorPairs,
          fairnessReport: report
        };
      }
    }

    return {
      seed: lastData.seed,
      config: lastData.config,
      items: lastData.items,
      injectedDistractorPairs: lastData.injectedDistractorPairs,
      fairnessReport: lastReport
    };
  }

  // ==================== 10. 三星评价模型 ====================
  function evaluateStars(params) {
    var timeLeft = Math.max(0, Number(params && params.timeLeft) || 0);
    var timeLimit = Math.max(1, Number(params && params.timeLimit) || 60);
    var revivesUsed = parseInt(params && params.revivesUsed, 10) || 0;
    var ratio = timeLeft / timeLimit;

    if (revivesUsed === 0 && ratio >= 0.30) {
      return 3;
    }
    if (revivesUsed === 0 && ratio >= 0.12) {
      return 2;
    }
    return 1;
  }

  return {
    MAX_STAGING_SLOTS: MAX_STAGING_SLOTS,
    DEFAULT_FREE_SHAKES: DEFAULT_FREE_SHAKES,
    BOOSTER_LIMITS: BOOSTER_LIMITS,
    ITEM_CATALOG_META: ITEM_CATALOG_META,
    DISTRACTOR_PAIR_DEFS: DISTRACTOR_PAIR_DEFS,
    SIMILARITY_MATRIX: SIMILARITY_MATRIX,
    CUSTOMER_ORDERS: CUSTOMER_ORDERS,
    hashSeed: hashSeed,
    createRng: createRng,
    makeLevelSeed: makeLevelSeed,
    deriveShakeRng: deriveShakeRng,
    getVisualSimilarity: getVisualSimilarity,
    getOrderById: getOrderById,
    getActiveOrders: getActiveOrders,
    pickPrimaryOrder: pickPrimaryOrder,
    getLevelConfig: getLevelConfig,
    assertMultiplesOfThreeStrict: assertMultiplesOfThreeStrict,
    computeOcclusionGraph: computeOcclusionGraph,
    simulateDeterministicShake: simulateDeterministicShake,
    simulateFingerStir: simulateFingerStir,
    verifyLevelFairness: verifyLevelFairness,
    generateVerifiedLevel: generateVerifiedLevel,
    evaluateStars: evaluateStars
  };
});
