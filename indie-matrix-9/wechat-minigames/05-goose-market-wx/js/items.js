/**
 * 05 抓大鹅·童年小卖部 — 微信/抖音原生小游戏图鉴纹理、小卖部设施与通行证数据模块
 * 纯 Canvas 离屏纹理生成，零图片包体开销，瞬时秒开（主包远小于 2MB）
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
    basinFill: ['#f8dda4', '#dfaf6b']
  },
  {
    id: 'grandma_table',
    emoji: '📺',
    shortName: '外婆盆',
    name: '📺 外婆红双喜搪瓷盆',
    rimOuter: '#d63629',
    rimInner: '#ffffff',
    basinFill: ['#fff9f2', '#f5dfd5']
  },
  {
    id: 'night_market',
    emoji: '🎪',
    shortName: '夜市摊',
    name: '🎪 夜市套圈大圆盆',
    rimOuter: '#2962cc',
    rimInner: '#5d9bff',
    basinFill: ['#e8f2ff', '#bfd8ff']
  },
  {
    id: 'cat_underbed',
    emoji: '🐱',
    shortName: '猫窝筐',
    name: '🐱 猫主子床底藏宝筐',
    rimOuter: '#9b5c34',
    rimInner: '#c88656',
    basinFill: ['#f6e3ce', '#dec0a1']
  }
];

var ITEMS_DB = [
  { id: 'goose_boss', name: '镇店大白鹅', shortTag: '大白鹅', shape: 'round', bg: '#fff9ec', edge: '#d49b35', border: '#ffae19', tagBg: '#e63e26', isBoss: true },
  { id: 'crispy_noodle', name: '小浣熊干脆面', shortTag: '干脆面', shape: 'squircle', bg: '#ffe5bf', edge: '#b85318', border: '#ef7a26', tagBg: '#c94c14' },
  { id: 'bubble_gum', name: '大大泡泡糖', shortTag: '泡泡糖', shape: 'squircle', bg: '#ffe2ee', edge: '#b82e67', border: '#f45b9a', tagBg: '#d63376' },
  { id: 'tin_frog', name: '发条铁皮青蛙', shortTag: '铁皮蛙', shape: 'round', bg: '#dff8e5', edge: '#1f7c42', border: '#35b565', tagBg: '#1e8444' },
  { id: 'orange_soda', name: '北冰洋汽水', shortTag: '橘子水', shape: 'capsuleV', bg: '#fff0d6', edge: '#bf5f0c', border: '#ff9224', tagBg: '#d9690b' },
  { id: 'brick_game', name: '方块掌机', shortTag: '游戏机', shape: 'capsuleV', bg: '#e5eeff', edge: '#294898', border: '#4d79e8', tagBg: '#2f54b0' },
  { id: 'rabbit_candy', name: '大白兔奶糖', shortTag: '大白兔', shape: 'capsuleH', bg: '#eef6ff', edge: '#1e539c', border: '#3882e8', tagBg: '#215db0' },
  { id: 'spicy_strip', name: '五毛大辣条', shortTag: '大辣条', shape: 'squircle', bg: '#ffe3dc', edge: '#a82214', border: '#e8432e', tagBg: '#bd2717' },
  { id: 'enamel_mug', name: '红双喜搪瓷杯', shortTag: '搪瓷杯', shape: 'squircle', bg: '#fff5f2', edge: '#ad2820', border: '#e5483d', tagBg: '#c22d24' },
  { id: 'haw_flakes', name: '果丹皮山楂片', shortTag: '山楂片', shape: 'round', bg: '#ffe5e8', edge: '#9c2839', border: '#d9485d', tagBg: '#ad2c40' },
  { id: 'water_rings', name: '水中套圈机', shortTag: '套圈机', shape: 'squircle', bg: '#def8ff', edge: '#15728f', border: '#2ab3db', tagBg: '#1780a1' },
  { id: 'marble_ball', name: '猫眼玻璃珠', shortTag: '玻璃珠', shape: 'round', bg: '#e3fbf6', edge: '#157868', border: '#22bda4', tagBg: '#168775' },
  { id: 'pop_candy', name: '爆炸跳跳糖', shortTag: '跳跳糖', shape: 'squircle', bg: '#f5e6ff', edge: '#6b28a8', border: '#a552f0', tagBg: '#7b30bf' },
  { id: 'cassette_tape', name: '经典老磁带', shortTag: '老磁带', shape: 'capsuleH', bg: '#eaeef5', edge: '#3d4c63', border: '#697f9e', tagBg: '#465773' },
  { id: 'tiger_balm', name: '红盒清凉油', shortTag: '清凉油', shape: 'round', bg: '#ffe8e0', edge: '#a82b12', border: '#e85133', tagBg: '#bf3215' },
  { id: 'yo_yo', name: '火力溜溜球', shortTag: '溜溜球', shape: 'round', bg: '#ffe4ea', edge: '#a61c3c', border: '#eb3b64', tagBg: '#bd2044' },
  { id: 'whistle_candy', name: '薄荷口哨糖', shortTag: '口哨糖', shape: 'round', bg: '#fff9db', edge: '#a87c11', border: '#f0b829', tagBg: '#bf8d13' },
  { id: 'flashlight', name: '铁皮手电筒', shortTag: '手电筒', shape: 'capsuleH', bg: '#e0f4e8', edge: '#235e46', border: '#3d9973', tagBg: '#27694e' }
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
    perkText: '颠筐冷却缩短 -0.35秒/级'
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
    perkText: '开局自动移出 1~2 格至暂存区'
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
    name: '黄金镇店大鹅霓虹招牌',
    baseCost: 760,
    costScale: 1.85,
    maxLv: 5,
    incomePerMin: [0, 98, 215, 360, 530, 740],
    perkText: '压箱底大白鹅金圈高亮 + 通关币'
  },
  {
    id: 'video_parlor',
    order: 6,
    icon: '📼',
    name: '二楼录像厅',
    baseCost: 1450,
    costScale: 1.9,
    maxLv: 5,
    incomePerMin: [0, 168, 360, 600, 880, 1220],
    perkText: '开局再移出 1 格 + 大亨通关分红'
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
      c.fillStyle = '#d97b38';
      c.beginPath();
      c.arc(0, s * 0.05, s * 0.24, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#fff';
      c.beginPath();
      c.arc(-s * 0.09, s * 0.04, s * 0.07, 0, Math.PI * 2);
      c.arc(s * 0.09, s * 0.04, s * 0.07, 0, Math.PI * 2);
      c.fill();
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

    case 'brick_game':
      c.fillStyle = '#4776eb';
      c.strokeStyle = '#1b3375';
      roundRect(c, -s * 0.35, -s * 0.48, s * 0.7, s * 0.92, s * 0.12);
      c.fill();
      c.stroke();
      c.fillStyle = '#b9d8a7';
      roundRect(c, -s * 0.24, -s * 0.38, s * 0.48, s * 0.4, s * 0.05);
      c.fill();
      c.fillStyle = '#ffd238';
      c.beginPath();
      c.arc(-s * 0.14, s * 0.2, s * 0.09, 0, Math.PI * 2);
      c.arc(s * 0.15, s * 0.18, s * 0.11, 0, Math.PI * 2);
      c.fill();
      break;

    case 'rabbit_candy':
      c.strokeStyle = '#173e78';
      c.fillStyle = '#4dabf7';
      c.beginPath();
      c.arc(-s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.arc(s * 0.44, 0, s * 0.14, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#ffffff';
      roundRect(c, -s * 0.38, -s * 0.24, s * 0.76, s * 0.48, s * 0.18);
      c.fill();
      c.stroke();
      c.fillStyle = '#228be6';
      c.fillRect(-s * 0.32, -s * 0.07, s * 0.64, s * 0.14);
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

    default: {
      // 通用怀旧精致徽章图案（搪瓷杯/山楂片/套圈机/玻璃珠/跳跳糖/老磁带/清凉油/溜溜球/口哨糖/手电筒）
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

function getItemSprite(itemId, dimmed) {
  var key = itemId + (dimmed ? '_dim' : '_lit');
  if (spriteCache[key]) return spriteCache[key];

  var item = ITEM_MAP[itemId] || ITEMS_DB[0];
  var size = 136;
  var r = 48;
  var off = Adapter.createOffscreenCanvas(size, size);
  var c = off.getContext('2d');

  c.save();
  c.translate(size / 2, size / 2 - 4);

  // 1. 立体厚边下唇
  c.save();
  c.translate(0, 7);
  drawShapePath(c, item.shape, r);
  c.fillStyle = item.edge;
  c.fill();
  c.lineWidth = 3;
  c.strokeStyle = '#3d1e0a';
  c.stroke();
  c.restore();

  // 2. 正面厚涂底板
  drawShapePath(c, item.shape, r);
  c.fillStyle = item.bg;
  c.fill();
  c.lineWidth = 3.5;
  c.strokeStyle = item.border;
  c.stroke();

  // 3. 顶部高光弧
  c.fillStyle = 'rgba(255,255,255,0.58)';
  c.beginPath();
  c.ellipse(0, -r * 0.65, r * 0.65, r * 0.24, 0, 0, Math.PI * 2);
  c.fill();

  // 4. 矢量图标主体
  drawItemIcon(c, itemId, r * 0.82);

  // 5. 底部中文短标签胶囊
  var tw = r * 1.38;
  var th = 19;
  var ty = r * 0.5;
  roundRect(c, -tw / 2, ty, tw, th, 9.5);
  c.fillStyle = item.tagBg;
  c.fill();
  c.lineWidth = 1.8;
  c.strokeStyle = '#ffffff';
  c.stroke();

  c.fillStyle = '#ffffff';
  c.font = 'bold 11px sans-serif';
  c.textAlign = 'center';
  c.textBaseline = 'middle';
  c.fillText(item.shortTag, 0, ty + th / 2 + 0.5);

  if (dimmed) {
    drawShapePath(c, item.shape, r * 1.02);
    c.fillStyle = 'rgba(38, 18, 6, 0.34)';
    c.fill();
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

  // 红领巾小装饰
  ctx.fillStyle = '#e82c20';
  ctx.beginPath();
  ctx.moveTo(-s * 0.26, -s * 0.06);
  ctx.lineTo(s * 0.26, -s * 0.06);
  ctx.lineTo(0, s * 0.28);
  ctx.closePath();
  ctx.fill();

  // 红鹅冠 + 橙扁嘴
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
  PROVINCES_DB: PROVINCES_DB,
  SHOP_FACILITIES: SHOP_FACILITIES,
  SEASON_PASS_TIERS: SEASON_PASS_TIERS,
  getItemSprite: getItemSprite,
  drawMascotGoose: drawMascotGoose
};
