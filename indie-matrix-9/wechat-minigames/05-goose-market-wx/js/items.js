/**
 * 05 翻翻小卖部 · 童年杂货铺 — 微信/抖音原生小游戏图鉴纹理、小卖部设施与通行证数据模块
 * 纯 Canvas 离屏纹理生成，36 种无版权通用怀旧好物（含 6 种视觉干扰物），零图片包体开销
 */
'use strict';

var Adapter = require('./wx-adapter');
var roundRect = Adapter.drawRoundRect;

var THEMES_DB = [
  {
    id: 'school_shop',
    emoji: '🍬',
    shortName: '小卖部',
    name: '🍬 校门口小卖部',
    rimOuter: '#c88742',
    rimInner: '#e7b16a',
    basinFill: ['#f8dda4', '#dfaf6b'],
    coreItems: [
      'crispy_noodle', 'bubble_gum', 'rabbit_candy', 'spicy_strip',
      'orange_soda', 'lemon_soda', 'brick_game', 'haw_flakes',
      'pop_candy', 'whistle_candy', 'auto_pencil_box', 'eraser_scented',
      'peach_candy', 'mint_candy'
    ]
  },
  {
    id: 'grandma_table',
    emoji: '📺',
    shortName: '外婆盆',
    name: '📺 外婆大红牡丹搪瓷盆',
    rimOuter: '#d63629',
    rimInner: '#ffffff',
    basinFill: ['#fff9f2', '#f5dfd5'],
    coreItems: [
      'enamel_mug', 'rabbit_candy', 'mint_candy', 'flashlight',
      'tiger_balm', 'floral_water', 'mosquito_coil', 'mini_tv',
      'cassette_tape', 'retro_radio', 'haw_flakes', 'plum_flakes',
      'orange_soda', 'umbrella_choc'
    ]
  },
  {
    id: 'night_market',
    emoji: '🎪',
    shortName: '夜市摊',
    name: '🎪 夜市套圈大圆盆',
    rimOuter: '#2962cc',
    rimInner: '#5d9bff',
    basinFill: ['#e8f2ff', '#bfd8ff'],
    coreItems: [
      'tin_frog', 'water_rings', 'marble_ball', 'yo_yo',
      'spinning_top', 'paper_cap_gun', 'slap_bracelet', 'brick_game',
      'retro_radio', 'shuttlecock', 'orange_soda', 'lemon_soda',
      'pop_candy', 'umbrella_choc'
    ]
  },
  {
    id: 'cat_underbed',
    emoji: '🐱',
    shortName: '猫窝筐',
    name: '🐱 猫主子床底藏宝筐',
    rimOuter: '#9b5c34',
    rimInner: '#c88656',
    basinFill: ['#f6e3ce', '#dec0a1'],
    coreItems: [
      'yarn_ball', 'dried_fish', 'shuttlecock', 'marble_ball',
      'eraser_scented', 'slap_bracelet', 'tin_frog', 'bubble_gum',
      'peach_candy', 'tiger_balm', 'whistle_candy', 'crispy_noodle',
      'spicy_strip', 'plum_flakes'
    ]
  }
];

var ITEMS_DB = [
  { id: 'goose_boss', name: '镇店招财鹅', shortTag: '招财鹅', shape: 'round', bg: '#fff9ec', edge: '#d49b35', border: '#ffae19', tagBg: '#e63e26', isBoss: true },
  { id: 'crispy_noodle', name: '香脆干脆面', shortTag: '干脆面', shape: 'squircle', bg: '#ffe5bf', edge: '#b85318', border: '#ef7a26', tagBg: '#c94c14' },
  { id: 'bubble_gum', name: '草莓泡泡糖', shortTag: '泡泡糖', shape: 'squircle', bg: '#ffe2ee', edge: '#b82e67', border: '#f45b9a', tagBg: '#d63376' },
  { id: 'tin_frog', name: '发条铁皮蛙', shortTag: '铁皮蛙', shape: 'round', bg: '#dff8e5', edge: '#1f7c42', border: '#35b565', tagBg: '#1e8444' },
  { id: 'orange_soda', name: '橘子味汽水', shortTag: '橘子水', shape: 'capsuleV', bg: '#fff0d6', edge: '#bf5f0c', border: '#ff9224', tagBg: '#d9690b' },
  { id: 'flashlight', name: '老式手电筒', shortTag: '手电筒', shape: 'capsuleH', bg: '#e0f4e8', edge: '#235e46', border: '#3d9973', tagBg: '#27694e' },
  { id: 'brick_game', name: '像素小掌机', shortTag: '小掌机', shape: 'capsuleV', bg: '#e5eeff', edge: '#294898', border: '#4d79e8', tagBg: '#2f54b0' },
  { id: 'rabbit_candy', name: '醇香大奶糖', shortTag: '大奶糖', shape: 'capsuleH', bg: '#fff7e0', edge: '#b57b1b', border: '#e6a82e', tagBg: '#b8760e' },
  { id: 'spicy_strip', name: '香辣小辣条', shortTag: '小辣条', shape: 'squircle', bg: '#ffe3dc', edge: '#a82214', border: '#e8432e', tagBg: '#bd2717' },
  { id: 'enamel_mug', name: '怀旧搪瓷杯', shortTag: '搪瓷杯', shape: 'squircle', bg: '#fff5f2', edge: '#ad2820', border: '#e5483d', tagBg: '#c22d24' },
  { id: 'haw_flakes', name: '酸甜山楂片', shortTag: '山楂片', shape: 'round', bg: '#ffe5e8', edge: '#9c2839', border: '#d9485d', tagBg: '#ad2c40' },
  { id: 'water_rings', name: '水中套圈机', shortTag: '套圈机', shape: 'squircle', bg: '#def8ff', edge: '#15728f', border: '#2ab3db', tagBg: '#1780a1' },
  { id: 'marble_ball', name: '彩色玻璃珠', shortTag: '玻璃珠', shape: 'round', bg: '#e3fbf6', edge: '#157868', border: '#22bda4', tagBg: '#168775' },
  { id: 'pop_candy', name: '噼啪跳跳糖', shortTag: '跳跳糖', shape: 'squircle', bg: '#f5e6ff', edge: '#6b28a8', border: '#a552f0', tagBg: '#7b30bf' },
  { id: 'umbrella_choc', name: '小伞巧克力', shortTag: '伞巧克', shape: 'capsuleV', bg: '#f9ece4', edge: '#733b1e', border: '#b56338', tagBg: '#854422' },
  { id: 'cassette_tape', name: '复古双轮磁带', shortTag: '老磁带', shape: 'capsuleH', bg: '#eaeef5', edge: '#3d4c63', border: '#697f9e', tagBg: '#465773' },
  { id: 'floral_water', name: '清凉花露水', shortTag: '花露水', shape: 'capsuleV', bg: '#dffae6', edge: '#166e35', border: '#29b85b', tagBg: '#1a7d3d' },
  { id: 'tiger_balm', name: '薄荷清凉油', shortTag: '清凉油', shape: 'round', bg: '#e2faeb', edge: '#166e3a', border: '#2cb865', tagBg: '#1a7d43' },
  { id: 'whistle_candy', name: '薄荷口哨糖', shortTag: '口哨糖', shape: 'round', bg: '#fff9db', edge: '#a87c11', border: '#f0b829', tagBg: '#bf8d13' },
  { id: 'yo_yo', name: '炫彩溜溜球', shortTag: '溜溜球', shape: 'round', bg: '#e4f0ff', edge: '#1d448f', border: '#3b74e6', tagBg: '#2453b8' },
  { id: 'slap_bracelet', name: '彩色啪啪圈', shortTag: '啪啪圈', shape: 'capsuleH', bg: '#e0f7ff', edge: '#11688a', border: '#24a8d9', tagBg: '#167da6' },
  { id: 'paper_cap_gun', name: '节日红响炮', shortTag: '红响炮', shape: 'round', bg: '#ffe1de', edge: '#991b14', border: '#e33930', tagBg: '#b32018' },
  { id: 'auto_pencil_box', name: '按键文具盒', shortTag: '文具盒', shape: 'capsuleH', bg: '#e3f2ff', edge: '#1c578f', border: '#3b92e6', tagBg: '#2065a6' },
  { id: 'eraser_scented', name: '水果香橡皮', shortTag: '香橡皮', shape: 'squircle', bg: '#e5fae8', edge: '#297a37', border: '#4ec262', tagBg: '#2f8c3f' },
  { id: 'plasticine_fig', name: '酸甜萝卜丝', shortTag: '萝卜丝', shape: 'capsuleV', bg: '#f7f3eb', edge: '#6e583b', border: '#a88960', tagBg: '#7d6443' },
  { id: 'mosquito_coil', name: '螺旋老蚊香', shortTag: '老蚊香', shape: 'round', bg: '#e2f5dc', edge: '#356e24', border: '#5eb344', tagBg: '#3e802a' },
  { id: 'shuttlecock', name: '五彩花毽子', shortTag: '花毽子', shape: 'capsuleV', bg: '#fff1fa', edge: '#8f2974', border: '#d94eb4', tagBg: '#a63087' },
  { id: 'mini_tv', name: '天线小彩电', shortTag: '小彩电', shape: 'squircle', bg: '#ebe8f5', edge: '#473c6e', border: '#7968b8', tagBg: '#534680' },
  { id: 'yarn_ball', name: '暖心毛线团', shortTag: '毛线团', shape: 'round', bg: '#f2e8ff', edge: '#5a2b8c', border: '#9055db', tagBg: '#6c34b0' },
  { id: 'dried_fish', name: '香辣小鱼干', shortTag: '小鱼干', shape: 'capsuleH', bg: '#ffeed9', edge: '#9c4e14', border: '#e6802e', tagBg: '#b55b18' },
  // 6 种视觉干扰物
  { id: 'lemon_soda', name: '柠檬味汽水', shortTag: '柠檬水', shape: 'capsuleV', bg: '#fff8d4', edge: '#b88b0b', border: '#f0c419', tagBg: '#c98e08' },
  { id: 'mint_candy', name: '冰爽薄荷糖', shortTag: '薄荷糖', shape: 'capsuleH', bg: '#f5fbe8', edge: '#6b8c23', border: '#9ec940', tagBg: '#6e941f' },
  { id: 'peach_candy', name: '水蜜桃软糖', shortTag: '桃软糖', shape: 'squircle', bg: '#ffe6ec', edge: '#b5385c', border: '#f0678e', tagBg: '#cf426a' },
  { id: 'plum_flakes', name: '话梅小圆片', shortTag: '话梅片', shape: 'round', bg: '#ffece6', edge: '#912816', border: '#de553b', tagBg: '#b53822' },
  { id: 'spinning_top', name: '木纹老陀螺', shortTag: '老陀螺', shape: 'round', bg: '#e8efff', edge: '#2d4682', border: '#5c7cd6', tagBg: '#3955a3' },
  { id: 'retro_radio', name: '袖珍收音机', shortTag: '收音机', shape: 'capsuleH', bg: '#ececf2', edge: '#474c5e', border: '#727994', tagBg: '#4c5266' }
];

var ITEM_MAP = {};
for (var i = 0; i < ITEMS_DB.length; i++) {
  ITEM_MAP[ITEMS_DB[i].id] = ITEMS_DB[i];
}

var PROVINCES_DB = [
  { id: 'gd', name: '广东队', cloudName: '广东省', base: 18420 },
  { id: 'sd', name: '山东队', cloudName: '山东省', base: 17690 },
  { id: 'sc', name: '四川队', cloudName: '四川省', base: 17210 },
  { id: 'js', name: '江苏队', cloudName: '江苏省', base: 16850 },
  { id: 'zj', name: '浙江队', cloudName: '浙江省', base: 16390 },
  { id: 'hn', name: '河南队', cloudName: '河南省', base: 15400 },
  { id: 'hb', name: '湖北队', cloudName: '湖北省', base: 14280 },
  { id: 'hun', name: '湖南队', cloudName: '湖南省', base: 13960 },
  { id: 'bj', name: '北京队', cloudName: '北京市', base: 13120 },
  { id: 'sh', name: '上海队', cloudName: '上海市', base: 12890 },
  { id: 'fj', name: '福建队', cloudName: '福建省', base: 11950 },
  { id: 'sx', name: '陕西队', cloudName: '陕西省', base: 11240 }
];

var SHOP_FACILITIES = [
  {
    id: 'candy_counter',
    order: 1,
    icon: '🍬',
    name: '玻璃糖果罐柜台',
    baseCost: 30,
    costScale: 1.65,
    maxLv: 5,
    incomePerMin: [0, 8, 18, 32, 50, 72],
    perkText: '三消额外奖币 +3~+15 🪙'
  },
  {
    id: 'rocking_car',
    order: 2,
    icon: '🎠',
    name: '门口 1 元摇摇车',
    baseCost: 85,
    costScale: 1.7,
    maxLv: 5,
    incomePerMin: [0, 16, 36, 62, 95, 135],
    perkText: '颠筐冷却缩短 · Lv.4加1次颠筐'
  },
  {
    id: 'popsicle_freezer',
    order: 3,
    icon: '🍦',
    name: '老式冰棍大冰柜',
    baseCost: 190,
    costScale: 1.75,
    maxLv: 5,
    incomePerMin: [0, 30, 68, 115, 175, 250],
    perkText: '每关倒计时额外延长 +3~+15 秒'
  },
  {
    id: 'arcade_cabinet',
    order: 4,
    icon: '🕹️',
    name: '街机游戏框体',
    baseCost: 380,
    costScale: 1.8,
    maxLv: 5,
    incomePerMin: [0, 56, 125, 210, 315, 440],
    perkText: '连消判定时间延长 + 连击币翻升'
  },
  {
    id: 'neon_goose_sign',
    order: 5,
    icon: '🪿',
    name: '黄金招财鹅招牌',
    baseCost: 760,
    costScale: 1.85,
    maxLv: 5,
    incomePerMin: [0, 98, 215, 360, 530, 740],
    perkText: '压箱底招财鹅金圈高亮 + 通关币'
  },
  {
    id: 'video_parlor',
    order: 6,
    icon: '📼',
    name: '二楼怀旧放映室',
    baseCost: 1450,
    costScale: 1.9,
    maxLv: 5,
    incomePerMin: [0, 168, 360, 600, 880, 1220],
    perkText: '订单小费 +15~+75% + 通关分红'
  }
];

var SEASON_PASS_TIERS = [];
(function initPassTiers() {
  var needs = [3, 6, 12, 20, 30, 42, 56, 72, 90, 112, 136, 164, 196, 232, 270];
  for (var idx = 0; idx < needs.length; idx++) {
    var lv = idx + 1;
    var fCoins = 35 + idx * 28;
    var gCoins = 85 + idx * 65;
    var gVoucher = lv % 3 === 0 ? 2 : 1;
    SEASON_PASS_TIERS.push({
      lv: lv,
      need: needs[idx],
      freeCoins: fCoins,
      freeLabel: '🪙+' + fCoins,
      goldCoins: gCoins,
      goldVoucher: gVoucher,
      goldLabel: '🪙+' + gCoins + ' 🎟️x' + gVoucher
    });
  }
})();

function drawShapePath(ctx, shape, r) {
  if (shape === 'capsuleH') {
    roundRect(ctx, -r * 1.06, -r * 0.85, r * 2.12, r * 1.7, r * 0.7);
  } else if (shape === 'capsuleV') {
    roundRect(ctx, -r * 0.86, -r * 1.05, r * 1.72, r * 2.1, r * 0.7);
  } else if (shape === 'squircle') {
    roundRect(ctx, -r * 0.95, -r * 0.95, r * 1.9, r * 1.9, r * 0.5);
  } else {
    ctx.beginPath();
    ctx.arc(0, 0, r, 0, Math.PI * 2);
    ctx.closePath();
  }
}

function drawItemIcon(c, itemId, s) {
  c.save();
  c.translate(0, -s * 0.14);
  c.lineJoin = 'round';
  c.lineCap = 'round';
  c.lineWidth = s * 0.075;

  switch (itemId) {
    case 'goose_boss':
      c.fillStyle = '#ffffff';
      c.strokeStyle = '#6b3e18';
      c.beginPath();
      c.ellipse(0, s * 0.14, s * 0.45, s * 0.34, 0, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.beginPath();
      c.arc(0, -s * 0.16, s * 0.29, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#f03e2f';
      c.beginPath();
      c.arc(0, -s * 0.43, s * 0.13, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#ff921c';
      c.beginPath();
      c.ellipse(0, -s * 0.08, s * 0.21, s * 0.1, 0, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#2b1405';
      c.beginPath();
      c.arc(-s * 0.11, -s * 0.2, s * 0.045, 0, Math.PI * 2);
      c.arc(s * 0.11, -s * 0.2, s * 0.045, 0, Math.PI * 2);
      c.fill();
      break;

    case 'crispy_noodle':
      c.fillStyle = '#ff7b24';
      c.strokeStyle = '#6e2c07';
      roundRect(c, -s * 0.42, -s * 0.44, s * 0.84, s * 0.84, s * 0.14);
      c.fill();
      c.stroke();
      c.fillStyle = '#ffd447';
      c.fillRect(-s * 0.38, -s * 0.4, s * 0.76, s * 0.14);
      c.fillStyle = '#ffe184';
      roundRect(c, -s * 0.26, -s * 0.16, s * 0.52, s * 0.4, s * 0.08);
      c.fill();
      c.strokeStyle = '#9c4b0e';
      c.beginPath();
      c.moveTo(-s * 0.18, s * 0.04);
      c.lineTo(s * 0.18, s * 0.04);
      c.stroke();
      break;

    case 'bubble_gum':
      c.fillStyle = '#ff5c9e';
      c.strokeStyle = '#7d1742';
      roundRect(c, -s * 0.4, -s * 0.32, s * 0.8, s * 0.64, s * 0.15);
      c.fill();
      c.stroke();
      c.fillStyle = '#ffc2dc';
      c.beginPath();
      c.arc(s * 0.1, -s * 0.16, s * 0.24, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      break;

    case 'peach_candy':
      c.fillStyle = '#ff85a2';
      c.strokeStyle = '#7a1f3d';
      roundRect(c, -s * 0.38, -s * 0.32, s * 0.76, s * 0.64, s * 0.16);
      c.fill();
      c.stroke();
      c.fillStyle = '#ffd0d9';
      c.beginPath();
      c.arc(0, s * 0.02, s * 0.2, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#40c057';
      c.beginPath();
      c.ellipse(s * 0.12, -s * 0.18, s * 0.11, s * 0.055, -0.4, 0, Math.PI * 2);
      c.fill();
      break;

    case 'tin_frog':
      c.strokeStyle = '#174f2b';
      c.fillStyle = '#ffd038';
      c.beginPath();
      c.arc(s * 0.42, -s * 0.05, s * 0.12, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#33c468';
      c.beginPath();
      c.ellipse(0, s * 0.05, s * 0.4, s * 0.3, 0, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#fff';
      c.beginPath();
      c.arc(-s * 0.18, -s * 0.22, s * 0.13, 0, Math.PI * 2);
      c.arc(s * 0.18, -s * 0.22, s * 0.13, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      break;

    case 'orange_soda':
      c.strokeStyle = '#7a3805';
      c.fillStyle = '#ff921c';
      roundRect(c, -s * 0.25, -s * 0.1, s * 0.5, s * 0.55, s * 0.14);
      c.fill();
      c.stroke();
      roundRect(c, -s * 0.12, -s * 0.44, s * 0.24, s * 0.36, s * 0.06);
      c.fill();
      c.stroke();
      c.fillStyle = '#e63929';
      roundRect(c, -s * 0.16, -s * 0.52, s * 0.32, s * 0.1, s * 0.04);
      c.fill();
      break;

    case 'lemon_soda':
      c.strokeStyle = '#785a06';
      c.fillStyle = '#ffd43b';
      roundRect(c, -s * 0.25, -s * 0.1, s * 0.5, s * 0.55, s * 0.14);
      c.fill();
      c.stroke();
      roundRect(c, -s * 0.12, -s * 0.44, s * 0.24, s * 0.36, s * 0.06);
      c.fill();
      c.stroke();
      c.fillStyle = '#2f9e44';
      roundRect(c, -s * 0.16, -s * 0.52, s * 0.32, s * 0.1, s * 0.04);
      c.fill();
      break;

    case 'brick_game':
      c.fillStyle = '#4776eb';
      c.strokeStyle = '#1b3375';
      roundRect(c, -s * 0.35, -s * 0.48, s * 0.7, s * 0.92, s * 0.12);
      c.fill();
      c.stroke();
      c.fillStyle = '#b9d8a7';
      roundRect(c, -s * 0.24, -s * 0.38, s * 0.48, s * 0.4, s * 0.05);
      c.fill();
      c.fillStyle = '#2d4722';
      c.fillRect(-s * 0.14, -s * 0.26, s * 0.08, s * 0.18);
      c.fillRect(-s * 0.02, -s * 0.32, s * 0.08, s * 0.24);
      c.fillStyle = '#ffd238';
      c.beginPath();
      c.arc(-s * 0.14, s * 0.2, s * 0.09, 0, Math.PI * 2);
      c.arc(s * 0.15, s * 0.18, s * 0.11, 0, Math.PI * 2);
      c.fill();
      break;

    case 'rabbit_candy':
      c.strokeStyle = '#754608';
      c.fillStyle = '#f5b83d';
      c.beginPath();
      c.arc(-s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.arc(s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#fff9eb';
      roundRect(c, -s * 0.38, -s * 0.24, s * 0.76, s * 0.48, s * 0.18);
      c.fill();
      c.stroke();
      c.fillStyle = '#f08c00';
      c.fillRect(-s * 0.32, s * 0.05, s * 0.64, s * 0.1);
      break;

    case 'mint_candy':
      c.strokeStyle = '#4c6614';
      c.fillStyle = '#94d82d';
      c.beginPath();
      c.arc(-s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.arc(s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#fffcf0';
      roundRect(c, -s * 0.38, -s * 0.24, s * 0.76, s * 0.48, s * 0.18);
      c.fill();
      c.stroke();
      c.fillStyle = '#74b816';
      c.fillRect(-s * 0.32, s * 0.05, s * 0.64, s * 0.1);
      break;

    case 'spicy_strip':
      c.fillStyle = '#e03131';
      c.strokeStyle = '#661008';
      for (var k = -1; k <= 1; k++) {
        roundRect(c, k * s * 0.22 - s * 0.09, -s * 0.4, s * 0.18, s * 0.78, s * 0.08);
        c.fill();
        c.stroke();
      }
      c.fillStyle = '#ffe066';
      c.beginPath();
      c.arc(-s * 0.2, -s * 0.1, s * 0.04, 0, Math.PI * 2);
      c.arc(0, s * 0.08, s * 0.04, 0, Math.PI * 2);
      c.arc(s * 0.2, -s * 0.15, s * 0.04, 0, Math.PI * 2);
      c.fill();
      break;

    case 'enamel_mug':
      c.strokeStyle = '#7d1b14';
      c.beginPath();
      c.arc(s * 0.32, s * 0.02, s * 0.16, -Math.PI * 0.5, Math.PI * 0.5);
      c.stroke();
      c.fillStyle = '#fffdf9';
      roundRect(c, -s * 0.35, -s * 0.35, s * 0.64, s * 0.72, s * 0.1);
      c.fill();
      c.stroke();
      c.fillStyle = '#e03126';
      c.fillRect(-s * 0.36, -s * 0.38, s * 0.66, s * 0.11);
      c.beginPath();
      c.arc(-s * 0.03, 0, s * 0.12, 0, Math.PI * 2);
      c.fill();
      break;

    case 'haw_flakes':
    case 'plum_flakes':
      c.strokeStyle = itemId === 'plum_flakes' ? '#6e1d0e' : '#751726';
      c.fillStyle = itemId === 'plum_flakes' ? '#db5038' : '#e85168';
      c.beginPath();
      c.arc(-s * 0.14, s * 0.12, s * 0.25, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.beginPath();
      c.arc(s * 0.14, s * 0.08, s * 0.25, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = itemId === 'plum_flakes' ? '#f5765c' : '#f56c82';
      c.beginPath();
      c.arc(0, -s * 0.14, s * 0.25, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      break;

    case 'cassette_tape':
    case 'retro_radio':
      c.fillStyle = itemId === 'retro_radio' ? '#596075' : '#576b8a';
      c.strokeStyle = '#232e40';
      roundRect(c, -s * 0.48, -s * 0.32, s * 0.96, s * 0.64, s * 0.1);
      c.fill();
      c.stroke();
      c.fillStyle = '#ffe082';
      c.fillRect(-s * 0.36, -s * 0.22, itemId === 'retro_radio' ? s * 0.44 : s * 0.72, s * 0.3);
      c.fillStyle = itemId === 'retro_radio' ? '#2d3240' : '#ffffff';
      c.beginPath();
      if (itemId === 'cassette_tape') {
        c.arc(-s * 0.18, -s * 0.07, s * 0.1, 0, Math.PI * 2);
      }
      c.arc(s * 0.2, -s * 0.07, s * 0.11, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      break;

    case 'yo_yo':
    case 'spinning_top':
      c.strokeStyle = itemId === 'spinning_top' ? '#1e2f5c' : '#143066';
      c.fillStyle = itemId === 'spinning_top' ? '#5c7cd6' : '#3b74e6';
      c.beginPath();
      c.arc(0, s * 0.02, s * 0.38, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = itemId === 'spinning_top' ? '#ff922b' : '#ffe066';
      c.beginPath();
      c.arc(0, s * 0.02, s * 0.13, 0, Math.PI * 2);
      c.fill();
      break;

    case 'flashlight':
      c.strokeStyle = '#1b4735';
      c.fillStyle = '#3b8c6b';
      roundRect(c, -s * 0.48, -s * 0.16, s * 0.68, s * 0.32, s * 0.1);
      c.fill(); c.stroke();
      c.fillStyle = '#e0e6e4';
      c.beginPath();
      c.moveTo(s * 0.2, -s * 0.18); c.lineTo(s * 0.48, -s * 0.32); c.lineTo(s * 0.48, s * 0.32); c.lineTo(s * 0.2, s * 0.18);
      c.closePath(); c.fill(); c.stroke();
      c.fillStyle = '#ffd43b';
      c.fillRect(s * 0.42, -s * 0.26, s * 0.06, s * 0.52);
      break;

    case 'auto_pencil_box':
      c.strokeStyle = '#1c4470';
      c.fillStyle = '#4a8fd6';
      roundRect(c, -s * 0.5, -s * 0.24, s * 1.0, s * 0.48, s * 0.08);
      c.fill(); c.stroke();
      var pColors = ['#e63946', '#ffbe2e', '#2ebd6b', '#ffffff'];
      for (var pk = 0; pk < 4; pk++) {
        c.fillStyle = pColors[pk];
        c.fillRect(-s * 0.36 + pk * s * 0.18, -s * 0.13, s * 0.12, s * 0.26);
      }
      break;

    case 'eraser_scented':
      c.strokeStyle = '#256b32';
      c.fillStyle = '#f5f2eb';
      roundRect(c, -s * 0.42, -s * 0.26, s * 0.84, s * 0.52, s * 0.08);
      c.fill(); c.stroke();
      c.fillStyle = '#4ec262';
      c.fillRect(-s * 0.16, -s * 0.26, s * 0.58, s * 0.52);
      c.strokeRect(-s * 0.16, -s * 0.26, s * 0.58, s * 0.52);
      break;

    case 'mosquito_coil':
      c.strokeStyle = '#2f6e22';
      c.lineWidth = s * 0.1;
      c.beginPath();
      for (var ma = 0; ma < Math.PI * 5.2; ma += 0.25) {
        var mr = s * 0.05 + ma * s * 0.025;
        if (ma === 0) c.moveTo(Math.cos(ma) * mr, Math.sin(ma) * mr);
        else c.lineTo(Math.cos(ma) * mr, Math.sin(ma) * mr);
      }
      c.stroke();
      c.fillStyle = '#ff6b35';
      c.beginPath(); c.arc(Math.cos(5.2 * Math.PI) * (s * 0.05 + 5.2 * Math.PI * s * 0.025), Math.sin(5.2 * Math.PI) * (s * 0.05 + 5.2 * Math.PI * s * 0.025), s * 0.07, 0, Math.PI * 2); c.fill();
      break;

    case 'shuttlecock':
      c.strokeStyle = '#732158';
      var fCols = ['#ff6b6b', '#ffd43b', '#51cf66', '#4dabf7'];
      for (var fi = 0; fi < 4; fi++) {
        c.fillStyle = fCols[fi];
        c.beginPath();
        c.ellipse(-s * 0.24 + fi * s * 0.16, -s * 0.16, s * 0.1, s * 0.34, -0.35 + fi * 0.23, 0, Math.PI * 2);
        c.fill(); c.stroke();
      }
      c.fillStyle = '#d9a441';
      c.beginPath(); c.arc(0, s * 0.32, s * 0.2, 0, Math.PI * 2); c.fill(); c.stroke();
      break;

    case 'mini_tv':
      c.strokeStyle = '#3b3161';
      c.fillStyle = '#8b7ec8';
      roundRect(c, -s * 0.44, -s * 0.28, s * 0.88, s * 0.62, s * 0.1);
      c.fill(); c.stroke();
      c.fillStyle = '#cfe8f5';
      roundRect(c, -s * 0.34, -s * 0.18, s * 0.5, s * 0.42, s * 0.05);
      c.fill();
      c.strokeStyle = '#3b3161';
      c.beginPath(); c.moveTo(-s * 0.1, -s * 0.28); c.lineTo(-s * 0.32, -s * 0.5); c.moveTo(s * 0.1, -s * 0.28); c.lineTo(s * 0.32, -s * 0.5); c.stroke();
      break;

    case 'yarn_ball':
      c.strokeStyle = '#5c3d1e';
      c.beginPath(); c.moveTo(-s * 0.44, -s * 0.4); c.lineTo(s * 0.44, s * 0.36); c.moveTo(s * 0.44, -s * 0.4); c.lineTo(-s * 0.44, s * 0.36); c.stroke();
      c.fillStyle = '#9055db'; c.strokeStyle = '#3f1973';
      c.beginPath(); c.arc(0, 0, s * 0.36, 0, Math.PI * 2); c.fill(); c.stroke();
      c.beginPath(); c.arc(-s * 0.08, -s * 0.04, s * 0.24, -0.6, 1.8); c.stroke();
      break;

    case 'dried_fish':
      c.strokeStyle = '#692f05'; c.fillStyle = '#f08c2e';
      c.beginPath(); c.moveTo(-s * 0.24, 0); c.lineTo(-s * 0.52, -s * 0.24); c.lineTo(-s * 0.52, s * 0.24); c.closePath(); c.fill(); c.stroke();
      c.beginPath(); c.ellipse(s * 0.08, 0, s * 0.38, s * 0.22, 0, 0, Math.PI * 2); c.fill(); c.stroke();
      c.fillStyle = '#2b1402'; c.beginPath(); c.arc(s * 0.28, -s * 0.06, s * 0.05, 0, Math.PI * 2); c.fill();
      break;

    case 'tiger_balm':
      c.strokeStyle = '#145a32'; c.fillStyle = '#d4a017';
      c.beginPath(); c.arc(0, 0, s * 0.42, 0, Math.PI * 2); c.fill(); c.stroke();
      c.fillStyle = '#e8f5e9';
      c.beginPath(); c.arc(0, 0, s * 0.30, 0, Math.PI * 2); c.fill(); c.stroke();
      c.fillStyle = '#1b5e20'; c.fillRect(-s * 0.16, -s * 0.08, s * 0.32, s * 0.16);
      break;

    case 'floral_water':
      c.strokeStyle = '#125c2c'; c.fillStyle = '#2fa859';
      roundRect(c, -s * 0.24, -s * 0.14, s * 0.48, s * 0.62, s * 0.1); c.fill(); c.stroke();
      c.fillStyle = '#f4f7f4'; c.fillRect(-s * 0.18, s * 0.02, s * 0.36, s * 0.34);
      c.fillStyle = '#1f6e3a'; roundRect(c, -s * 0.12, -s * 0.46, s * 0.24, s * 0.34, s * 0.06); c.fill(); c.stroke();
      break;

    case 'umbrella_choc':
      c.strokeStyle = '#5c2d12'; c.lineWidth = s * 0.07;
      c.beginPath(); c.moveTo(0, -s * 0.05); c.lineTo(0, s * 0.44); c.arc(-s * 0.08, s * 0.44, s * 0.08, 0, Math.PI); c.stroke();
      c.fillStyle = '#e65141';
      c.beginPath(); c.moveTo(0, -s * 0.48); c.lineTo(s * 0.38, -s * 0.02); c.lineTo(-s * 0.38, -s * 0.02); c.closePath(); c.fill(); c.stroke();
      break;

    case 'pop_candy':
      c.strokeStyle = '#561c85'; c.fillStyle = '#a552f0';
      roundRect(c, -s * 0.36, -s * 0.44, s * 0.72, s * 0.88, s * 0.08); c.fill(); c.stroke();
      c.fillStyle = '#ffe066';
      c.beginPath(); c.arc(-s * 0.14, -s * 0.12, s * 0.08, 0, Math.PI * 2); c.arc(s * 0.15, s * 0.05, s * 0.09, 0, Math.PI * 2); c.arc(-s * 0.05, s * 0.22, s * 0.07, 0, Math.PI * 2); c.fill();
      break;

    case 'marble_ball':
      c.strokeStyle = '#115e52'; c.fillStyle = '#38c9b0';
      c.beginPath(); c.arc(0, 0, s * 0.38, 0, Math.PI * 2); c.fill(); c.stroke();
      c.strokeStyle = '#ffd43b'; c.lineWidth = s * 0.09;
      c.beginPath(); c.moveTo(-s * 0.22, -s * 0.14); c.quadraticCurveTo(0, s * 0.18, s * 0.22, -s * 0.08); c.stroke();
      c.fillStyle = 'rgba(255,255,255,0.75)'; c.beginPath(); c.arc(-s * 0.12, -s * 0.16, s * 0.08, 0, Math.PI * 2); c.fill();
      break;

    case 'water_rings':
      c.strokeStyle = '#115e78'; c.fillStyle = '#35b7db';
      roundRect(c, -s * 0.38, -s * 0.36, s * 0.76, s * 0.72, s * 0.12); c.fill(); c.stroke();
      c.fillStyle = '#def8ff'; roundRect(c, -s * 0.28, -s * 0.24, s * 0.56, s * 0.44, s * 0.06); c.fill();
      c.strokeStyle = '#ff6b6b'; c.lineWidth = s * 0.06; c.beginPath(); c.arc(-s * 0.1, 0, s * 0.1, 0, Math.PI * 2); c.stroke();
      c.strokeStyle = '#ffd43b'; c.beginPath(); c.arc(s * 0.12, -s * 0.06, s * 0.09, 0, Math.PI * 2); c.stroke();
      break;

    case 'slap_bracelet':
      c.strokeStyle = '#0c526e'; c.fillStyle = '#24a8d9';
      roundRect(c, -s * 0.48, -s * 0.18, s * 0.96, s * 0.36, s * 0.18); c.fill(); c.stroke();
      c.fillStyle = '#ffe066'; c.fillRect(-s * 0.26, -s * 0.18, s * 0.16, s * 0.36); c.fillRect(s * 0.1, -s * 0.18, s * 0.16, s * 0.36);
      break;

    case 'paper_cap_gun':
      c.strokeStyle = '#75110b'; c.fillStyle = '#e33930';
      c.beginPath(); c.arc(0, 0, s * 0.38, 0, Math.PI * 2); c.fill(); c.stroke();
      c.fillStyle = '#ffe066';
      for (var cp = 0; cp < 6; cp++) {
        var ca = (cp * Math.PI * 2) / 6;
        c.beginPath(); c.arc(Math.cos(ca) * s * 0.22, Math.sin(ca) * s * 0.22, s * 0.06, 0, Math.PI * 2); c.fill();
      }
      break;

    case 'whistle_candy':
      c.strokeStyle = '#8f6908'; c.fillStyle = '#fff3bf';
      c.beginPath(); c.arc(0, 0, s * 0.38, 0, Math.PI * 2); c.fill(); c.stroke();
      c.fillStyle = '#f0b829'; c.beginPath(); c.arc(0, 0, s * 0.14, 0, Math.PI * 2); c.fill();
      break;

    case 'plasticine_fig':
      c.strokeStyle = '#5c4930'; c.fillStyle = '#e6d8c3';
      roundRect(c, -s * 0.3, -s * 0.44, s * 0.6, s * 0.88, s * 0.12); c.fill(); c.stroke();
      c.fillStyle = '#b56e35'; c.fillRect(-s * 0.2, -s * 0.28, s * 0.4, s * 0.56);
      break;

    default: {
      var meta = ITEM_MAP[itemId] || ITEMS_DB[1];
      c.fillStyle = meta.border;
      c.strokeStyle = meta.edge;
      c.beginPath();
      c.arc(0, 0, s * 0.36, 0, Math.PI * 2);
      c.fill();
      c.stroke();
      c.fillStyle = '#fff9eb';
      c.beginPath();
      c.arc(-s * 0.08, -s * 0.08, s * 0.14, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#ffd43b';
      c.beginPath();
      c.arc(s * 0.12, s * 0.12, s * 0.1, 0, Math.PI * 2);
      c.fill();
      break;
    }
  }
  c.restore();
}

var spriteCache = {};

var ITEM_ASPECT = {
  orange_soda: [0.68, 1.18], lemon_soda: [0.68, 1.18], floral_water: [0.68, 1.18],
  brick_game: [0.72, 1.14], spicy_strip: [0.68, 1.18], umbrella_choc: [0.68, 1.16],
  shuttlecock: [0.76, 1.12], plasticine_fig: [0.72, 1.12],
  rabbit_candy: [1.26, 0.72], mint_candy: [1.26, 0.72], flashlight: [1.30, 0.66],
  auto_pencil_box: [1.34, 0.68], cassette_tape: [1.22, 0.78], retro_radio: [1.18, 0.82],
  dried_fish: [1.24, 0.74], slap_bracelet: [1.22, 0.70],
  crispy_noodle: [0.92, 1.06], enamel_mug: [0.94, 1.04], water_rings: [0.94, 1.04],
  pop_candy: [0.94, 1.04], mini_tv: [1.06, 0.94], bubble_gum: [1.08, 0.84],
  peach_candy: [1.04, 0.88], eraser_scented: [1.04, 0.88]
};

function getItemSprite(itemId, dimmed) {
  var key = itemId + (dimmed ? '_dim' : '_lit');
  if (spriteCache[key]) return spriteCache[key];

  var asp = ITEM_ASPECT[itemId] || [1, 1];
  var size = 136;
  var r = 48;
  var off = Adapter.createOffscreenCanvas(size, size);
  var c = off.getContext('2d');

  // 纯真实物件剪影（移除统一圆角白底牌与正面汉字）
  c.save();
  c.translate(size / 2, size / 2);
  c.shadowColor = 'rgba(40, 18, 6, 0.30)';
  c.shadowBlur = 5;
  c.shadowOffsetY = 3;
  drawItemIcon(c, itemId, r * (asp[0] > 1.15 || asp[1] > 1.1 ? 1.18 : 1.12));
  c.restore();

  c.save();
  c.globalCompositeOperation = 'source-atop';
  if (itemId === 'orange_soda' || itemId === 'lemon_soda' || itemId === 'floral_water') {
    var gGrad = c.createLinearGradient(size * 0.34, 0, size * 0.5, 0);
    gGrad.addColorStop(0, 'rgba(255,255,255,0)');
    gGrad.addColorStop(0.5, 'rgba(255,255,255,0.40)');
    gGrad.addColorStop(1, 'rgba(255,255,255,0)');
    c.fillStyle = gGrad;
    c.fillRect(size * 0.32, size * 0.14, size * 0.18, size * 0.72);
  } else if (itemId === 'rabbit_candy' || itemId === 'mint_candy' || itemId === 'crispy_noodle' || itemId === 'dried_fish' || itemId === 'pop_candy') {
    c.translate(size / 2, size / 2);
    c.rotate(-0.32);
    c.fillStyle = 'rgba(255,255,255,0.32)';
    c.fillRect(-9, -size * 0.6, 11, size * 1.2);
    c.setTransform(1, 0, 0, 1, 0, 0);
  }
  if (dimmed) {
    c.fillStyle = 'rgba(46, 24, 9, 0.38)';
    c.fillRect(0, 0, size, size);
  }
  c.restore();

  spriteCache[key] = off;
  return off;
}

function drawMascotGoose(ctx, cx, cy, scale, timeSec, honkAmt) {
  ctx.save();
  var bob = Math.sin(timeSec * 3.8) * 3 - (honkAmt || 0) * 6;
  ctx.translate(cx, cy + bob);
  var s = scale;

  ctx.fillStyle = 'rgba(105, 58, 18, 0.16)';
  ctx.beginPath();
  ctx.ellipse(0, s * 0.72, s * 0.72, s * 0.18, 0, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = '#ff921c';
  ctx.strokeStyle = '#5c3010';
  ctx.lineWidth = 2.4;
  ctx.beginPath();
  ctx.ellipse(-s * 0.24, s * 0.64, s * 0.17, s * 0.08, -0.15, 0, Math.PI * 2);
  ctx.ellipse(s * 0.24, s * 0.64, s * 0.17, s * 0.08, 0.15, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  ctx.fillStyle = '#ffffff';
  ctx.beginPath();
  ctx.ellipse(0, s * 0.22, s * 0.58, s * 0.43, 0, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  roundRect(ctx, -s * 0.21, -s * 0.6, s * 0.42, s * 0.66, s * 0.21);
  ctx.fill();
  ctx.stroke();

  ctx.beginPath();
  ctx.arc(0, -s * 0.56, s * 0.33, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  ctx.fillStyle = '#e82c20';
  ctx.beginPath();
  ctx.moveTo(-s * 0.26, -s * 0.06);
  ctx.lineTo(s * 0.26, -s * 0.06);
  ctx.lineTo(0, s * 0.28);
  ctx.closePath();
  ctx.fill();

  ctx.fillStyle = '#f03e2f';
  ctx.beginPath();
  ctx.arc(0, -s * 0.88, s * 0.13, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  ctx.fillStyle = '#ff921c';
  ctx.beginPath();
  ctx.ellipse(0, -s * 0.46, s * 0.24, s * 0.1, 0, 0, Math.PI * 2);
  ctx.fill();
  ctx.stroke();

  ctx.fillStyle = '#291507';
  ctx.beginPath();
  ctx.arc(-s * 0.14, -s * 0.6, s * 0.048, 0, Math.PI * 2);
  ctx.arc(s * 0.14, -s * 0.6, s * 0.048, 0, Math.PI * 2);
  ctx.fill();

  if (honkAmt > 0.15) {
    ctx.fillStyle = '#d93829';
    ctx.font = 'bold 13px sans-serif';
    ctx.fillText('嘎嘎!', s * 0.45, -s * 0.62);
  }
  ctx.restore();
}

module.exports = {
  THEMES_DB: THEMES_DB,
  ITEMS_DB: ITEMS_DB,
  ITEM_MAP: ITEM_MAP,
  ITEM_ASPECT: ITEM_ASPECT,
  PROVINCES_DB: PROVINCES_DB,
  SHOP_FACILITIES: SHOP_FACILITIES,
  SEASON_PASS_TIERS: SEASON_PASS_TIERS,
  getItemSprite: getItemSprite,
  drawMascotGoose: drawMascotGoose
};
