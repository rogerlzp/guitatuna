/* global window, document */
(function () {
  'use strict';

  // ==================== 4 大怀旧主题关卡配置 ====================
  var THEMES_DB = [
    {
      id: 'school_shop',
      emoji: '🍬',
      shortName: '小卖部',
      name: '🍬 校门口小卖部',
      vesselName: '圆润大竹筐',
      desc: '放学铃一响百米冲刺！竹筐里堆满五毛零食与掌机玩具',
      bgTint: ['#fff2d6', '#ffdca0'],
      rimOuter: '#c88742',
      rimInner: '#e7b16a',
      basinFill: ['#f8dda4', '#dfaf6b'],
      coreItems: [
        'crispy_noodle', 'bubble_gum', 'rabbit_candy', 'spicy_strip',
        'orange_soda', 'brick_game', 'haw_flakes', 'pop_candy',
        'whistle_candy', 'auto_pencil_box', 'eraser_scented', 'plasticine_fig'
      ]
    },
    {
      id: 'grandma_table',
      emoji: '📺',
      shortName: '外婆茶几',
      name: '📺 90年代外婆家茶几',
      vesselName: '红双喜牡丹搪瓷盆',
      desc: '蒲扇摇啊摇，大红搪瓷盆里装着奶糖、清凉油和老磁带',
      bgTint: ['#ffeedd', '#ffd1b8'],
      rimOuter: '#d63629',
      rimInner: '#ffffff',
      basinFill: ['#fff9f2', '#f5dfd5'],
      coreItems: [
        'enamel_mug', 'rabbit_candy', 'flashlight', 'tiger_balm',
        'floral_water', 'mosquito_coil', 'mini_tv', 'cassette_tape',
        'yarn_ball', 'haw_flakes', 'orange_soda', 'umbrella_choc'
      ]
    },
    {
      id: 'night_market',
      emoji: '🎪',
      shortName: '夜市地摊',
      name: '🎪 夜市套圈地摊',
      vesselName: '霓虹蓝大圆盆',
      desc: '十块钱三十个圈！铁皮青蛙、溜溜球和镇摊大白鹅等你套中',
      bgTint: ['#eef2ff', '#d5dcff'],
      rimOuter: '#2962cc',
      rimInner: '#5d9bff',
      basinFill: ['#e8f2ff', '#bfd8ff'],
      coreItems: [
        'tin_frog', 'water_rings', 'marble_ball', 'yo_yo',
        'paper_cap_gun', 'slap_bracelet', 'brick_game', 'shuttlecock',
        'orange_soda', 'pop_candy', 'umbrella_choc', 'whistle_candy'
      ]
    },
    {
      id: 'cat_underbed',
      emoji: '🐱',
      shortName: '猫床底堆',
      name: '🐱 猫主子床底赃物堆',
      vesselName: '藤编藏宝猫窝筐',
      desc: '失踪半年的橡皮、毛线团、玻璃珠和小鱼仔全被藏在这儿！',
      bgTint: ['#fff5eb', '#f5d8bd'],
      rimOuter: '#9b5c34',
      rimInner: '#c88656',
      basinFill: ['#f6e3ce', '#dec0a1'],
      coreItems: [
        'yarn_ball', 'dried_fish', 'shuttlecock', 'marble_ball',
        'eraser_scented', 'slap_bracelet', 'tin_frog', 'bubble_gum',
        'tiger_balm', 'whistle_candy', 'crispy_noodle', 'spicy_strip'
      ]
    }
  ];

  // ==================== 8 款通关解锁大白鹅装扮 ====================
  var GOOSE_SKINS = [
    {
      id: 'classic',
      name: '村口霸主原皮鹅',
      unlockLv: 0,
      desc: '经典红冠白肚皮，昂首挺胸巡视整条胡同，战斗力爆表！'
    },
    {
      id: 'scarf_student',
      name: '红领巾三好学生鹅',
      unlockLv: 1,
      desc: '戴上小黄帽与鲜艳红领巾，每天准时在校门口小卖部站岗！'
    },
    {
      id: 'sunglasses_boss',
      name: '夜市墨镜金链鹅',
      unlockLv: 2,
      desc: '酷炫黑超配大金链子，套圈地摊最难套中的头号神秘大奖！'
    },
    {
      id: 'grandma_flower',
      name: '外婆牡丹花袄鹅',
      unlockLv: 3,
      desc: '外婆亲手缝的大红牡丹花棉背心，穿起来暖和又喜庆！'
    },
    {
      id: 'chef_wok',
      name: '颠锅大厨铁勺鹅',
      unlockLv: 4,
      desc: '头顶高高白厨帽，专治各种压箱底疑难杂症，一颠一个准！'
    },
    {
      id: 'cat_ears',
      name: '喵星卧底毛绒鹅',
      unlockLv: 5,
      desc: '戴上粉嫩猫耳发箍潜伏床底，成功查获猫主子全部私房钱！'
    },
    {
      id: 'king_crown',
      name: '纯金皇冠省冠鹅',
      unlockLv: 6,
      desc: '镶钻纯金皇冠加身，代表家乡战队出征全国省份战力榜！'
    },
    {
      id: 'astronaut',
      name: '泡泡糖太空漫游鹅',
      unlockLv: 7,
      desc: '用大大泡泡糖吹成透明宇航头盔，载着童年梦想直冲云霄！'
    }
  ];

  // ==================== 30 种童年怀旧小卖部图鉴 ====================
  var ITEMS_DB = [
    {
      id: 'goose_boss',
      name: '镇店大白鹅',
      shortTag: '大白鹅',
      shape: 'round',
      bg: '#fff9ec',
      edge: '#d49b35',
      border: '#ffae19',
      tagBg: '#e63e26',
      isBoss: true,
      desc: '压箱底王牌神兽！红冠橙嘴大白肚，抓出全部三只即可荣耀通关！'
    },
    {
      id: 'crispy_noodle',
      name: '小浣熊干脆面',
      shortTag: '干脆面',
      shape: 'squircle',
      bg: '#ffe5bf',
      edge: '#b85318',
      border: '#ef7a26',
      tagBg: '#c94c14',
      desc: '先捏碎再撒粉摇匀！当年省下早饭钱买一整箱，只为集齐水浒108将闪卡！'
    },
    {
      id: 'bubble_gum',
      name: '大大泡泡糖',
      shortTag: '泡泡糖',
      shape: 'squircle',
      bg: '#ffe2ee',
      edge: '#b82e67',
      border: '#f45b9a',
      tagBg: '#d63376',
      desc: '经典粉红草莓味小方块，比赛谁吹的泡泡更大，破了糊一脸也哈哈大笑！'
    },
    {
      id: 'tin_frog',
      name: '发条铁皮青蛙',
      shortTag: '铁皮蛙',
      shape: 'round',
      bg: '#dff8e5',
      edge: '#1f7c42',
      border: '#35b565',
      tagBg: '#1e8444',
      desc: '拧紧侧边小钥匙，放地上嘎哒嘎哒原地蹦跶，每一道划痕都是童年勋章！'
    },
    {
      id: 'orange_soda',
      name: '北冰洋橘子汽水',
      shortTag: '橘子水',
      shape: 'capsuleV',
      bg: '#fff0d6',
      edge: '#bf5f0c',
      border: '#ff9224',
      tagBg: '#d9690b',
      desc: '厚玻璃瓶配铁皮压盖，起子一撬呲啦冒白气，盛夏一口冰爽到天灵盖！'
    },
    {
      id: 'flashlight',
      name: '老式绿皮手电筒',
      shortTag: '手电筒',
      shape: 'capsuleH',
      bg: '#e0f4e8',
      edge: '#235e46',
      border: '#3d9973',
      tagBg: '#27694e',
      desc: '铁壳装两节一号大电池，夜里往天上一照，坚信自己发出了奥特曼光束！'
    },
    {
      id: 'brick_game',
      name: '俄罗斯方块掌机',
      shortTag: '游戏机',
      shape: 'capsuleV',
      bg: '#e5eeff',
      edge: '#294898',
      border: '#4d79e8',
      tagBg: '#2f54b0',
      desc: '号称9999合1黑白液晶屏，哒哒哒的黄色按键声里藏着整个暑假的快乐！'
    },
    {
      id: 'rabbit_candy',
      name: '大白兔奶糖',
      shortTag: '大白兔',
      shape: 'capsuleH',
      bg: '#eef6ff',
      edge: '#1e539c',
      border: '#3882e8',
      tagBg: '#215db0',
      desc: '蓝白糖纸剥开还有一层神奇糯米纸，舌尖含化的奶香甜了整整三代人！'
    },
    {
      id: 'spicy_strip',
      name: '五毛大辣条',
      shortTag: '大辣条',
      shape: 'squircle',
      bg: '#ffe3dc',
      edge: '#a82214',
      border: '#e8432e',
      tagBg: '#bd2717',
      desc: '红油芝麻香飘半间教室，和同桌一人分一根，就是最铁的过命交情！'
    },
    {
      id: 'enamel_mug',
      name: '搪瓷红双喜杯',
      shortTag: '搪瓷杯',
      shape: 'squircle',
      bg: '#fff5f2',
      edge: '#ad2820',
      border: '#e5483d',
      tagBg: '#c22d24',
      desc: '杯沿磕掉一块瓷也摔不坏，外婆泡麦乳精和冰糖菊花茶的御用神杯！'
    },
    {
      id: 'haw_flakes',
      name: '果丹皮山楂片',
      shortTag: '山楂片',
      shape: 'round',
      bg: '#ffe5e8',
      edge: '#9c2839',
      border: '#d9485d',
      tagBg: '#ad2c40',
      desc: '圆圆一筒十小片，总爱假装是武侠剧里的九转仙丹分给小伙伴解救内伤！'
    },
    {
      id: 'water_rings',
      name: '水中套圈游戏机',
      shortTag: '套圈机',
      shape: 'squircle',
      bg: '#def8ff',
      edge: '#15728f',
      border: '#2ab3db',
      tagBg: '#1780a1',
      desc: '全凭左右两个软胶气泵按钮吹水流，把全部彩圈套上细针那一刻堪比夺冠！'
    },
    {
      id: 'marble_ball',
      name: '七彩猫眼玻璃珠',
      shortTag: '玻璃珠',
      shape: 'round',
      bg: '#e3fbf6',
      edge: '#157868',
      border: '#22bda4',
      tagBg: '#168775',
      desc: '蹲在泥巴地挖小坑，大拇指一弹清脆撞击，赢满两裤兜走路都叮当响！'
    },
    {
      id: 'pop_candy',
      name: '跳跳糖爆炸果',
      shortTag: '跳跳糖',
      shape: 'squircle',
      bg: '#f5e6ff',
      edge: '#6b28a8',
      border: '#a552f0',
      tagBg: '#7b30bf',
      desc: '一整包倒进嘴里噼里啪啦放小鞭炮，非要张开嘴让同桌听舌头上的响声！'
    },
    {
      id: 'umbrella_choc',
      name: '花伞巧克力棒',
      shortTag: '伞巧克',
      shape: 'capsuleV',
      bg: '#f9ece4',
      edge: '#733b1e',
      border: '#b56338',
      tagBg: '#854422',
      desc: '弯钩塑料柄配亮闪闪彩锡纸，吃完巧克力还要把小伞留着给玩具遮阳！'
    },
    {
      id: 'cassette_tape',
      name: '周董经典老磁带',
      shortTag: '老磁带',
      shape: 'capsuleH',
      bg: '#eaeef5',
      edge: '#3d4c63',
      border: '#697f9e',
      tagBg: '#465773',
      desc: '磁带松了就拿2B铅笔插进齿孔转几圈，折叠歌词本被工工整整抄满同学录！'
    },
    {
      id: 'floral_water',
      name: '六神绿瓶花露水',
      shortTag: '花露水',
      shape: 'capsuleV',
      bg: '#dffae6',
      edge: '#166e35',
      border: '#29b85b',
      tagBg: '#1a7d3d',
      desc: '经典深绿玻璃瓶，夏夜凉席上洒几滴清香驱蚊，凉快得裹紧小毛巾被！'
    },
    {
      id: 'tiger_balm',
      name: '红铁盒清凉油',
      shortTag: '清凉油',
      shape: 'round',
      bg: '#ffe8e0',
      edge: '#a82b12',
      border: '#e85133',
      tagBg: '#bf3215',
      desc: '全人类最难抠开的袖珍红铁盒！蚊子包涂一点、上课犯困抹一点瞬间清醒！'
    },
    {
      id: 'whistle_candy',
      name: '口哨糖吹响圈',
      shortTag: '口哨糖',
      shape: 'round',
      bg: '#fff9db',
      edge: '#a87c11',
      border: '#f0b829',
      tagBg: '#bf8d13',
      desc: '纯白薄荷甜圈中间带风孔，一边控制口水一边吹出响亮哨音震翻整条走廊！'
    },
    {
      id: 'yo_yo',
      name: '火力少年溜溜球',
      shortTag: '溜溜球',
      shape: 'round',
      bg: '#ffe4ea',
      edge: '#a61c3c',
      border: '#eb3b64',
      tagBg: '#bd2044',
      desc: '睡眠、遛狗、天外银龙！校门口耍出一套连招立马收获十几个崇拜眼神！'
    },
    {
      id: 'slap_bracelet',
      name: '啪啪圈卡通手环',
      shortTag: '啪啪圈',
      shape: 'capsuleH',
      bg: '#fff0db',
      edge: '#b56112',
      border: '#f5922f',
      tagBg: '#cc6e14',
      desc: '内置薄铁片一掰笔直，往手腕上啪地一拍自动卷紧，上课偷拍被收走一抽屉！'
    },
    {
      id: 'paper_cap_gun',
      name: '八响火药红砸炮',
      shortTag: '红砸炮',
      shape: 'round',
      bg: '#ffe1de',
      edge: '#991b14',
      border: '#e33930',
      tagBg: '#b32018',
      desc: '红色塑料小圆圈带八颗火药粒，拿小鹅卵石一砸砰地冒白烟，年味十足！'
    },
    {
      id: 'auto_pencil_box',
      name: '机关弹射文具盒',
      shortTag: '文具盒',
      shape: 'capsuleH',
      bg: '#e3f2ff',
      edge: '#1c578f',
      border: '#3b92e6',
      tagBg: '#2065a6',
      desc: '一排密码按键按下去咔嚓弹出削笔刀、橡皮仓和温度计，堪比课桌变形金刚！'
    },
    {
      id: 'eraser_scented',
      name: '西瓜香香橡皮擦',
      shortTag: '香橡皮',
      shape: 'squircle',
      bg: '#e5fae8',
      edge: '#297a37',
      border: '#4ec262',
      tagBg: '#2f8c3f',
      desc: '红瓤绿皮散发浓郁水果香，错别字经常擦黑一片，但全班同学都想借去闻！'
    },
    {
      id: 'plasticine_fig',
      name: '无花果干丝小袋',
      shortTag: '无花果',
      shape: 'capsuleV',
      bg: '#f7f3eb',
      edge: '#6e583b',
      border: '#a88960',
      tagBg: '#7d6443',
      desc: '一毛钱小小白色印花袋，酸甜白霜丝一根一根抿着吃，长大才知是萝卜丝！'
    },
    {
      id: 'mosquito_coil',
      name: '绿盘铁架老蚊香',
      shortTag: '老蚊香',
      shape: 'round',
      bg: '#e2f5dc',
      edge: '#356e24',
      border: '#5eb344',
      tagBg: '#3e802a',
      desc: '把两盘咬合的蚊香完整拆开不断裂，是每个小孩夏天最有成就感的手工活！'
    },
    {
      id: 'shuttlecock',
      name: '五彩鸡毛花毽子',
      shortTag: '花毽子',
      shape: 'capsuleV',
      bg: '#fff1fa',
      edge: '#8f2974',
      border: '#d94eb4',
      tagBg: '#a63087',
      desc: '铜钱铁垫扎上鲜艳彩羽，课间十分钟围成一圈上下翻飞，猫主子也超爱扑！'
    },
    {
      id: 'mini_tv',
      name: '雪花屏大肚彩电',
      shortTag: '老彩电',
      shape: 'squircle',
      bg: '#ebe8f5',
      edge: '#473c6e',
      border: '#7968b8',
      tagBg: '#534680',
      desc: '头顶两根兔耳天线，画面出雪花只要往电视顶上拍两巴掌就奇迹般清晰！'
    },
    {
      id: 'yarn_ball',
      name: '外婆大红毛线团',
      shortTag: '毛线团',
      shape: 'round',
      bg: '#ffe6eb',
      edge: '#9e223d',
      border: '#e64568',
      tagBg: '#b82847',
      desc: '插着两根光滑竹针织毛衣，一不留神就被小橘猫踢进床底滚成一团乱麻！'
    },
    {
      id: 'dried_fish',
      name: '香辣小鱼仔零食',
      shortTag: '小鱼仔',
      shape: 'capsuleH',
      bg: '#ffeed9',
      edge: '#9c4e14',
      border: '#e6802e',
      tagBg: '#b55b18',
      desc: '金黄铝箔小包封装整条洞庭湖小银鱼，连家里猫主子闻见都要喵喵讨食！'
    }
  ];

  // ==================== 全国抓鹅省份战力榜配置（对齐云端 SQLite 省份键名 + 离线平滑兜底） ====================
  var PROVINCES_DB = [
    { id: 'gd', name: '广东队', cloudName: '广东省', tag: '粤', base: 18420 },
    { id: 'sd', name: '山东队', cloudName: '山东省', tag: '鲁', base: 17690 },
    { id: 'sc', name: '四川队', cloudName: '四川省', tag: '川', base: 17210 },
    { id: 'js', name: '江苏队', cloudName: '江苏省', tag: '苏', base: 16850 },
    { id: 'zj', name: '浙江队', cloudName: '浙江省', tag: '浙', base: 16390 },
    { id: 'hn', name: '河南队', cloudName: '河南省', tag: '豫', base: 15400 },
    { id: 'hb', name: '湖北队', cloudName: '湖北省', tag: '鄂', base: 14280 },
    { id: 'hun', name: '湖南队', cloudName: '湖南省', tag: '湘', base: 13960 },
    { id: 'bj', name: '北京队', cloudName: '北京市', tag: '京', base: 13120 },
    { id: 'sh', name: '上海队', cloudName: '上海市', tag: '沪', base: 12890 },
    { id: 'fj', name: '福建队', cloudName: '福建省', tag: '闽', base: 11950 },
    { id: 'sx', name: '陕西队', cloudName: '陕西省', tag: '陕', base: 11240 },
    { id: 'cq', name: '重庆队', cloudName: '重庆市', tag: '渝', base: 10860 },
    { id: 'heb', name: '河北队', cloudName: '河北省', tag: '冀', base: 10520 },
    { id: 'ah', name: '安徽队', cloudName: '安徽省', tag: '皖', base: 10180 },
    { id: 'db', name: '东北联队', cloudName: '东北三省', tag: '吉辽黑', base: 9890 },
    { id: 'gx', name: '广西队', cloudName: '广西壮族自治区', tag: '桂', base: 9540 },
    { id: 'jx', name: '江西队', cloudName: '江西省', tag: '赣', base: 9210 }
  ];

  // ==================== 🏪 90年代校门口小卖部 · 6大进货装修设施配置 ====================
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
      desc: '摆满大白兔、口哨糖与大大泡泡糖的木框玻璃柜台，放学小学生的第一站！',
      perkShort: '三消怀旧币加成',
      perkDetail: function (lv) {
        var bonus = lv <= 0 ? 3 : lv * 3;
        return '永久特权：局内每消除 1 组怀旧零食额外 +' + bonus + ' 🪙';
      }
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
      desc: '“爸爸的爸爸叫爷爷~”投币一响整条巷子最靓的仔，全天候自动揽客！',
      perkShort: '颠筐冷却缩短',
      perkDetail: function (lv) {
        var reduce = ((lv <= 0 ? 1 : lv) * 0.35).toFixed(2);
        return '永久特权：局内免费「👋 颠筐」冷却缩短 ' + reduce + ' 秒';
      }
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
      desc: '厚棉被盖着的卧式白冰柜，揭开冒着仙气，绿舌头与老冰棍日销百根！',
      perkShort: '开局自动移出格',
      perkDetail: function (lv) {
        var cnt = lv >= 3 ? 2 : 1;
        return '永久特权：每局开场自动将 ' + cnt + ' 件顶层杂物移入暂存区';
      }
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
      desc: '恐龙快打与拳皇97摇杆搓出火星子，围观同学里三层外三层！',
      perkShort: '连击时间延长',
      perkDetail: function (lv) {
        var extraSec = ((lv <= 0 ? 1 : lv) * 0.65).toFixed(1);
        return '永久特权：局内连消 COMBO 判定延长 +' + extraSec + ' 秒且连击币翻升';
      }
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
      desc: '夜幕降临金光闪耀半条街！镇店大白鹅亲自代言的校门口地标招牌！',
      perkShort: '大鹅金光透视+通关币',
      perkDetail: function (lv) {
        var clearCoin = (lv <= 0 ? 1 : lv) * 35;
        return '永久特权：压箱底大鹅泛起霓虹金光 + 通关额外奖 +' + clearCoin + ' 🪙';
      }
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
      desc: '二楼雅座循环放映周星驰与古惑仔经典港片，小卖部晋升商业帝国！',
      perkShort: '开局再移1格+大亨头衔',
      perkDetail: function (lv) {
        var clearBonus = (lv <= 0 ? 1 : lv) * 50;
        return '永久特权：开局再多移出 1 格至暂存区 + 通关大亨分红 +' + clearBonus + ' 🪙';
      }
    }
  ];

  // ==================== 🎟️ 童年抓鹅赛季通行证（Lv.1 ~ Lv.15 双轨制） ====================
  var SEASON_PASS_TIERS = [
    { lv: 1, need: 3, free: { coins: 40, vouchers: 0, label: '🪙 40 怀旧币' }, gold: { coins: 90, vouchers: 1, label: '🪙 90币 + 🎟️免广券x1' } },
    { lv: 2, need: 6, free: { coins: 55, vouchers: 0, label: '🪙 55 怀旧币' }, gold: { coins: 120, vouchers: 1, label: '🪙 120币 + 🎟️免广券x1' } },
    { lv: 3, need: 12, free: { coins: 70, vouchers: 1, label: '🪙 70币 + 🎟️免广券x1' }, gold: { coins: 150, vouchers: 1, skinId: 'scarf_student', label: '🎀 红领巾鹅 + 150币' } },
    { lv: 4, need: 20, free: { coins: 85, vouchers: 0, label: '🪙 85 怀旧币' }, gold: { coins: 180, vouchers: 1, label: '🪙 180币 + 🎟️免广券x1' } },
    { lv: 5, need: 30, free: { coins: 110, vouchers: 1, label: '🪙 110币 + 🎟️免广券x1' }, gold: { coins: 240, vouchers: 2, skinId: 'sunglasses_boss', label: '🎀 墨镜金链鹅 + 240币' } },
    { lv: 6, need: 42, free: { coins: 130, vouchers: 0, label: '🪙 130 怀旧币' }, gold: { coins: 280, vouchers: 1, label: '🪙 280币 + 🎟️免广券x1' } },
    { lv: 7, need: 56, free: { coins: 150, vouchers: 0, label: '🪙 150 怀旧币' }, gold: { coins: 320, vouchers: 2, label: '🪙 320币 + 🎟️免广券x2' } },
    { lv: 8, need: 72, free: { coins: 180, vouchers: 1, label: '🪙 180币 + 🎟️免广券x1' }, gold: { coins: 380, vouchers: 2, skinId: 'chef_wok', label: '🎀 颠锅大厨鹅 + 380币' } },
    { lv: 9, need: 90, free: { coins: 210, vouchers: 0, label: '🪙 210 怀旧币' }, gold: { coins: 430, vouchers: 1, label: '🪙 430币 + 🎟️免广券x1' } },
    { lv: 10, need: 112, free: { coins: 250, vouchers: 1, label: '🪙 250币 + 🎟️免广券x1' }, gold: { coins: 520, vouchers: 2, skinId: 'king_crown', label: '👑 省冠皇冠鹅 + 520币' } },
    { lv: 11, need: 136, free: { coins: 280, vouchers: 0, label: '🪙 280 怀旧币' }, gold: { coins: 580, vouchers: 2, label: '🪙 580币 + 🎟️免广券x2' } },
    { lv: 12, need: 164, free: { coins: 320, vouchers: 1, label: '🪙 320币 + 🎟️免广券x1' }, gold: { coins: 660, vouchers: 2, label: '🪙 660币 + 🎟️免广券x2' } },
    { lv: 13, need: 196, free: { coins: 360, vouchers: 0, label: '🪙 360 怀旧币' }, gold: { coins: 750, vouchers: 2, label: '🪙 750币 + 🎟️免广券x2' } },
    { lv: 14, need: 232, free: { coins: 420, vouchers: 1, label: '🪙 420币 + 🎟️免广券x1' }, gold: { coins: 880, vouchers: 3, label: '🪙 880币 + 🎟️免广券x3' } },
    { lv: 15, need: 270, free: { coins: 500, vouchers: 2, label: '🪙 500币 + 🎟️免广券x2' }, gold: { coins: 1200, vouchers: 5, skinId: 'astronaut', label: '🚀 太空漫游鹅 + 1200币' } }
  ];

  // ==================== 3秒模拟激励视频怀旧小剧场文案 ====================
  var RETRO_ADS = [
    {
      icon: '🍜',
      title: '小浣熊干脆面 · 水浒卡大放送！',
      desc: '先捏碎，再撒粉，摇一摇香脆一整天，集齐宋江呼保义！'
    },
    {
      icon: '🍬',
      title: '大白兔奶糖 · 七颗奶糖一杯奶！',
      desc: '浓浓奶香化不开，过年揣满两口袋，童年甜蜜天花板！'
    },
    {
      icon: '🫧',
      title: '大大泡泡糖 · 超人变身吹大泡！',
      desc: '粉红草莓香甜Q弹，看看谁吹的泡泡能遮住整张脸！'
    },
    {
      icon: '🍊',
      title: '冰镇橘子汽水 · 夏日小卖部顶流！',
      desc: '玻璃瓶碰撞叮当响，呲啦一口气爽翻整个暑假午后！'
    }
  ];

  var ITEM_MAP = {};
  for (var i = 0; i < ITEMS_DB.length; i++) {
    ITEM_MAP[ITEMS_DB[i].id] = ITEMS_DB[i];
  }

  // ==================== 矢量绘制辅助工具 ====================
  function roundRectPath(ctx, x, y, w, h, r) {
    var rr = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + rr, y);
    ctx.arcTo(x + w, y, x + w, y + h, rr);
    ctx.arcTo(x + w, y + h, x, y + h, rr);
    ctx.arcTo(x, y + h, x, y, rr);
    ctx.arcTo(x, y, x + w, y, rr);
    ctx.closePath();
  }

  function drawTokenShapePath(ctx, shape, r) {
    if (shape === 'capsuleH') {
      roundRectPath(ctx, -r * 1.08, -r * 0.86, r * 2.16, r * 1.72, r * 0.72);
    } else if (shape === 'capsuleV') {
      roundRectPath(ctx, -r * 0.88, -r * 1.06, r * 1.76, r * 2.12, r * 0.72);
    } else if (shape === 'squircle') {
      roundRectPath(ctx, -r * 0.96, -r * 0.96, r * 1.92, r * 1.92, r * 0.52);
    } else {
      ctx.beginPath();
      ctx.arc(0, 0, r, 0, Math.PI * 2);
      ctx.closePath();
    }
  }

  // ==================== 30 种怀旧物件厚涂风高辨识度矢量图标 ====================
  function drawItemArtwork(ctx, itemId, s, skinId) {
    ctx.save();
    ctx.translate(0, -s * 0.13);
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';

    switch (itemId) {
      case 'goose_boss': {
        // 白胖鹅头 + 红鹅冠 + 橙扁嘴 + 装扮彩蛋
        ctx.fillStyle = '#ffffff';
        ctx.strokeStyle = '#6b3e18';
        ctx.lineWidth = s * 0.08;
        ctx.beginPath();
        ctx.ellipse(0, s * 0.14, s * 0.46, s * 0.36, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(0, -s * 0.16, s * 0.3, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 红冠肉瘤
        ctx.fillStyle = '#f03e2f';
        ctx.beginPath();
        ctx.arc(0, -s * 0.44, s * 0.13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 橙扁嘴
        ctx.fillStyle = '#ff921c';
        ctx.beginPath();
        ctx.ellipse(0, -s * 0.08, s * 0.22, s * 0.1, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 灵动小眼睛
        ctx.fillStyle = '#2d1606';
        ctx.beginPath();
        ctx.arc(-s * 0.12, -s * 0.2, s * 0.045, 0, Math.PI * 2);
        ctx.arc(s * 0.12, -s * 0.2, s * 0.045, 0, Math.PI * 2);
        ctx.fill();

        // 皮肤小配饰
        if (skinId === 'sunglasses_boss') {
          ctx.fillStyle = '#1f2430';
          ctx.fillRect(-s * 0.24, -s * 0.26, s * 0.2, s * 0.11);
          ctx.fillRect(s * 0.04, -s * 0.26, s * 0.2, s * 0.11);
          ctx.fillRect(-s * 0.05, -s * 0.23, s * 0.1, s * 0.04);
        } else if (skinId === 'scarf_student') {
          ctx.fillStyle = '#e82c20';
          ctx.beginPath();
          ctx.moveTo(-s * 0.22, s * 0.06);
          ctx.lineTo(s * 0.22, s * 0.06);
          ctx.lineTo(0, s * 0.32);
          ctx.closePath();
          ctx.fill();
        } else if (skinId === 'king_crown') {
          ctx.fillStyle = '#ffd43b';
          ctx.beginPath();
          ctx.moveTo(-s * 0.2, -s * 0.42);
          ctx.lineTo(-s * 0.14, -s * 0.62);
          ctx.lineTo(0, -s * 0.48);
          ctx.lineTo(s * 0.14, -s * 0.62);
          ctx.lineTo(s * 0.2, -s * 0.42);
          ctx.closePath();
          ctx.fill();
          ctx.stroke();
        }
        break;
      }

      case 'crispy_noodle': {
        // 橙红锯齿包装袋 + 小浣熊圆脸
        ctx.fillStyle = '#ff7b24';
        ctx.strokeStyle = '#6e2c07';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.44, -s * 0.46, s * 0.88, s * 0.88, s * 0.14);
        ctx.fill();
        ctx.stroke();

        // 顶部金边
        ctx.fillStyle = '#ffd447';
        ctx.fillRect(-s * 0.4, -s * 0.43, s * 0.8, s * 0.14);

        // 小浣熊萌脸
        ctx.fillStyle = '#d97b38';
        ctx.beginPath();
        ctx.arc(0, s * 0.04, s * 0.26, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#fff5e6';
        ctx.beginPath();
        ctx.ellipse(-s * 0.1, s * 0.05, s * 0.09, s * 0.07, 0, 0, Math.PI * 2);
        ctx.ellipse(s * 0.1, s * 0.05, s * 0.09, s * 0.07, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#3b1d09';
        ctx.beginPath();
        ctx.arc(-s * 0.09, s * 0.05, s * 0.035, 0, Math.PI * 2);
        ctx.arc(s * 0.09, s * 0.05, s * 0.035, 0, Math.PI * 2);
        ctx.arc(0, s * 0.13, s * 0.04, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'bubble_gum': {
        // 粉红糖纸 + 大圆泡泡
        ctx.fillStyle = '#ff5c9e';
        ctx.strokeStyle = '#7d1742';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.42, -s * 0.34, s * 0.84, s * 0.68, s * 0.16);
        ctx.fill();
        ctx.stroke();

        // 糖纸两翼蝴蝶结
        ctx.fillStyle = '#ff8fbc';
        ctx.beginPath();
        ctx.arc(-s * 0.46, 0, s * 0.13, 0, Math.PI * 2);
        ctx.arc(s * 0.46, 0, s * 0.13, 0, Math.PI * 2);
        ctx.fill();

        // 高光粉泡泡
        ctx.fillStyle = '#ffc2dc';
        ctx.beginPath();
        ctx.arc(s * 0.12, -s * 0.18, s * 0.25, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(s * 0.04, -s * 0.26, s * 0.07, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'tin_frog': {
        // 铁皮绿青蛙 + 金色发条钥匙
        ctx.strokeStyle = '#174f2b';
        ctx.lineWidth = s * 0.07;
        // 发条钥匙
        ctx.fillStyle = '#ffd038';
        ctx.beginPath();
        ctx.arc(s * 0.44, -s * 0.06, s * 0.13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 蛙身
        ctx.fillStyle = '#33c468';
        ctx.beginPath();
        ctx.ellipse(0, s * 0.05, s * 0.42, s * 0.32, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 黄肚花纹
        ctx.fillStyle = '#d9f99d';
        ctx.beginPath();
        ctx.ellipse(0, s * 0.12, s * 0.25, s * 0.16, 0, 0, Math.PI * 2);
        ctx.fill();

        // 大蛙眼
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(-s * 0.2, -s * 0.24, s * 0.14, 0, Math.PI * 2);
        ctx.arc(s * 0.2, -s * 0.24, s * 0.14, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#1a2e1f';
        ctx.beginPath();
        ctx.arc(-s * 0.2, -s * 0.24, s * 0.06, 0, Math.PI * 2);
        ctx.arc(s * 0.2, -s * 0.24, s * 0.06, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'orange_soda': {
        // 橘子汽水玻璃瓶
        ctx.strokeStyle = '#7a3805';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#ff921c';
        // 瓶身
        roundRectPath(ctx, -s * 0.26, -s * 0.12, s * 0.52, s * 0.58, s * 0.16);
        ctx.fill();
        ctx.stroke();
        // 瓶颈
        roundRectPath(ctx, -s * 0.13, -s * 0.46, s * 0.26, s * 0.38, s * 0.07);
        ctx.fill();
        ctx.stroke();
        // 铁瓶盖
        ctx.fillStyle = '#e63929';
        roundRectPath(ctx, -s * 0.17, -s * 0.54, s * 0.34, s * 0.11, s * 0.05);
        ctx.fill();
        ctx.stroke();
        // 白标贴+小橘子
        ctx.fillStyle = '#fff8eb';
        ctx.fillRect(-s * 0.22, s * 0.06, s * 0.44, s * 0.2);
        ctx.fillStyle = '#ff6b1a';
        ctx.beginPath();
        ctx.arc(0, s * 0.16, s * 0.08, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'flashlight': {
        // 复古绿铁皮手电筒 + 暖黄光束
        ctx.fillStyle = 'rgba(255, 224, 92, 0.78)';
        ctx.beginPath();
        ctx.moveTo(s * 0.24, -s * 0.18);
        ctx.lineTo(s * 0.56, -s * 0.38);
        ctx.lineTo(s * 0.56, s * 0.26);
        ctx.lineTo(s * 0.24, s * 0.08);
        ctx.closePath();
        ctx.fill();

        ctx.strokeStyle = '#184733';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#2ea371';
        roundRectPath(ctx, -s * 0.5, -s * 0.17, s * 0.66, s * 0.28, s * 0.09);
        ctx.fill();
        ctx.stroke();

        // 银色灯头碗
        ctx.fillStyle = '#dce5ed';
        roundRectPath(ctx, s * 0.1, -s * 0.26, s * 0.22, s * 0.46, s * 0.07);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'brick_game': {
        // 蓝色掌机 + 液晶屏 + 黄色十字键
        ctx.fillStyle = '#4776eb';
        ctx.strokeStyle = '#1b3375';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.36, -s * 0.5, s * 0.72, s * 0.96, s * 0.13);
        ctx.fill();
        ctx.stroke();

        // 绿灰屏幕
        ctx.fillStyle = '#b9d8a7';
        roundRectPath(ctx, -s * 0.25, -s * 0.4, s * 0.5, s * 0.42, s * 0.06);
        ctx.fill();
        ctx.stroke();

        // 屏幕内俄罗斯方块
        ctx.fillStyle = '#2d4722';
        ctx.fillRect(-s * 0.14, -s * 0.22, s * 0.12, s * 0.12);
        ctx.fillRect(-s * 0.02, -s * 0.22, s * 0.12, s * 0.12);
        ctx.fillRect(-s * 0.02, -s * 0.34, s * 0.12, s * 0.12);

        // 黄色按键
        ctx.fillStyle = '#ffd238';
        ctx.beginPath();
        ctx.arc(-s * 0.15, s * 0.22, s * 0.09, 0, Math.PI * 2);
        ctx.arc(s * 0.16, s * 0.18, s * 0.11, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'rabbit_candy': {
        // 蓝白大白兔糖纸两端拧花
        ctx.strokeStyle = '#173e78';
        ctx.lineWidth = s * 0.065;
        ctx.fillStyle = '#4a94f7';
        // 左右糖纸翼
        ctx.beginPath();
        ctx.moveTo(-s * 0.32, 0);
        ctx.lineTo(-s * 0.56, -s * 0.24);
        ctx.lineTo(-s * 0.56, s * 0.24);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        ctx.beginPath();
        ctx.moveTo(s * 0.32, 0);
        ctx.lineTo(s * 0.56, -s * 0.24);
        ctx.lineTo(s * 0.56, s * 0.24);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        // 白色糖体 + 蓝条 + 小白兔耳
        ctx.fillStyle = '#ffffff';
        roundRectPath(ctx, -s * 0.35, -s * 0.25, s * 0.7, s * 0.5, s * 0.16);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#256de0';
        ctx.fillRect(-s * 0.33, s * 0.08, s * 0.66, s * 0.1);
        ctx.fillStyle = '#e83a2d';
        ctx.beginPath();
        ctx.ellipse(-s * 0.06, -s * 0.08, s * 0.05, s * 0.13, -0.2, 0, Math.PI * 2);
        ctx.ellipse(s * 0.07, -s * 0.08, s * 0.05, s * 0.13, 0.2, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'spicy_strip': {
        // 红油辣条 + 芝麻粒
        ctx.strokeStyle = '#6e1108';
        ctx.lineWidth = s * 0.065;
        var offsets = [-0.22, 0, 0.22];
        for (var li = 0; li < 3; li++) {
          ctx.fillStyle = li === 1 ? '#f04426' : '#d62e15';
          roundRectPath(ctx, offsets[li] * s - s * 0.11, -s * 0.44, s * 0.22, s * 0.84, s * 0.09);
          ctx.fill();
          ctx.stroke();
        }
        // 白芝麻点缀
        ctx.fillStyle = '#fff4bd';
        ctx.beginPath();
        ctx.arc(-s * 0.2, -s * 0.16, s * 0.035, 0, Math.PI * 2);
        ctx.arc(0, s * 0.06, s * 0.035, 0, Math.PI * 2);
        ctx.arc(s * 0.2, -s * 0.08, s * 0.035, 0, Math.PI * 2);
        ctx.arc(0, -s * 0.24, s * 0.035, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'enamel_mug': {
        // 白底红边搪瓷杯 + 红双喜图案
        ctx.strokeStyle = '#7d1b14';
        ctx.lineWidth = s * 0.07;
        // 杯把手
        ctx.beginPath();
        ctx.arc(s * 0.34, s * 0.02, s * 0.18, -Math.PI * 0.5, Math.PI * 0.5);
        ctx.stroke();

        ctx.fillStyle = '#fffdf9';
        roundRectPath(ctx, -s * 0.36, -s * 0.36, s * 0.68, s * 0.76, s * 0.1);
        ctx.fill();
        ctx.stroke();

        // 红杯沿与红底线
        ctx.fillStyle = '#e03126';
        ctx.fillRect(-s * 0.38, -s * 0.4, s * 0.72, s * 0.12);
        ctx.fillRect(-s * 0.34, s * 0.24, s * 0.64, s * 0.09);

        // 红双喜方章
        ctx.fillRect(-s * 0.15, -s * 0.12, s * 0.26, s * 0.26);
        ctx.fillStyle = '#fffdf9';
        ctx.fillRect(-s * 0.04, -s * 0.12, s * 0.04, s * 0.26);
        ctx.fillRect(-s * 0.15, -s * 0.01, s * 0.26, s * 0.04);
        break;
      }

      case 'haw_flakes': {
        // 叠放圆山楂片
        ctx.strokeStyle = '#751726';
        ctx.lineWidth = s * 0.065;
        var centers = [
          [-0.16, 0.14, '#d93b52'],
          [0.16, 0.1, '#e85168'],
          [-0.02, -0.14, '#f56c82']
        ];
        for (var hi = 0; hi < centers.length; hi++) {
          ctx.fillStyle = centers[hi][2];
          ctx.beginPath();
          ctx.arc(centers[hi][0] * s, centers[hi][1] * s, s * 0.27, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
        }
        break;
      }

      case 'water_rings': {
        // 水中套圈机 + 两枚彩圈
        ctx.fillStyle = '#4ad2f5';
        ctx.strokeStyle = '#11586e';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.44, -s * 0.4, s * 0.88, s * 0.78, s * 0.18);
        ctx.fill();
        ctx.stroke();

        // 细针
        ctx.strokeStyle = '#ffffff';
        ctx.lineWidth = s * 0.05;
        ctx.beginPath();
        ctx.moveTo(-s * 0.18, s * 0.18);
        ctx.lineTo(-s * 0.18, -s * 0.14);
        ctx.moveTo(s * 0.18, s * 0.18);
        ctx.lineTo(s * 0.18, -s * 0.14);
        ctx.stroke();

        // 小彩圈
        ctx.strokeStyle = '#ff4757';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(-s * 0.18, -s * 0.04, s * 0.11, 0, Math.PI * 2);
        ctx.stroke();
        ctx.strokeStyle = '#ffd43b';
        ctx.beginPath();
        ctx.arc(s * 0.16, -s * 0.18, s * 0.11, 0, Math.PI * 2);
        ctx.stroke();
        break;
      }

      case 'marble_ball': {
        // 晶莹玻璃珠 + 猫眼螺旋芯
        ctx.fillStyle = '#5ef2db';
        ctx.strokeStyle = '#0f5c4f';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.42, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 内部三色花瓣芯
        ctx.fillStyle = '#ff6b6b';
        ctx.beginPath();
        ctx.ellipse(0, 0, s * 0.28, s * 0.1, 0.6, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#339af0';
        ctx.beginPath();
        ctx.ellipse(0, 0, s * 0.28, s * 0.1, -0.7, 0, Math.PI * 2);
        ctx.fill();

        // 玻璃强高光
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(-s * 0.15, -s * 0.16, s * 0.1, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'pop_candy': {
        // 紫色跳跳糖包装 + 黄色爆炸闪电星
        ctx.fillStyle = '#9c4df5';
        ctx.strokeStyle = '#471580';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.42, -s * 0.42, s * 0.84, s * 0.82, s * 0.14);
        ctx.fill();
        ctx.stroke();

        // 黄色爆炸闪电
        ctx.fillStyle = '#ffe033';
        ctx.beginPath();
        ctx.moveTo(s * 0.06, -s * 0.32);
        ctx.lineTo(-s * 0.2, s * 0.02);
        ctx.lineTo(s * 0.02, s * 0.02);
        ctx.lineTo(-s * 0.08, s * 0.32);
        ctx.lineTo(s * 0.22, -s * 0.04);
        ctx.lineTo(0, -s * 0.04);
        ctx.closePath();
        ctx.fill();
        break;
      }

      case 'umbrella_choc': {
        // 花伞巧克力 + 粉弯柄
        ctx.strokeStyle = '#5c2b12';
        ctx.lineWidth = s * 0.075;
        ctx.beginPath();
        ctx.moveTo(0, 0);
        ctx.lineTo(0, s * 0.32);
        ctx.arc(-s * 0.1, s * 0.32, s * 0.1, 0, Math.PI);
        ctx.stroke();

        // 锥形巧克力伞面
        ctx.fillStyle = '#8c4620';
        ctx.beginPath();
        ctx.moveTo(0, -s * 0.46);
        ctx.lineTo(-s * 0.42, s * 0.06);
        ctx.lineTo(s * 0.42, s * 0.06);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        // 彩锡纸条纹
        ctx.fillStyle = '#ff6b81';
        ctx.beginPath();
        ctx.moveTo(0, -s * 0.46);
        ctx.lineTo(-s * 0.14, s * 0.06);
        ctx.lineTo(s * 0.14, s * 0.06);
        ctx.closePath();
        ctx.fill();
        break;
      }

      case 'cassette_tape': {
        // 复古磁带双转轮
        ctx.fillStyle = '#576b8a';
        ctx.strokeStyle = '#232e40';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.5, -s * 0.34, s * 1.0, s * 0.68, s * 0.1);
        ctx.fill();
        ctx.stroke();

        // 暖黄贴纸条
        ctx.fillStyle = '#ffe082';
        ctx.fillRect(-s * 0.4, -s * 0.24, s * 0.8, s * 0.34);

        // 双齿轮孔
        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(-s * 0.2, -s * 0.07, s * 0.11, 0, Math.PI * 2);
        ctx.arc(s * 0.2, -s * 0.07, s * 0.11, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'floral_water': {
        // 经典翠绿修长玻璃瓶 + 金色喷头盖
        ctx.strokeStyle = '#0e4d23';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#22c45e';
        roundRectPath(ctx, -s * 0.24, -s * 0.16, s * 0.48, s * 0.62, s * 0.16);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffd43b';
        roundRectPath(ctx, -s * 0.12, -s * 0.48, s * 0.24, s * 0.32, s * 0.06);
        ctx.fill();
        ctx.stroke();

        // 金框小标贴
        ctx.fillStyle = '#d8f5a2';
        roundRectPath(ctx, -s * 0.16, s * 0.02, s * 0.32, s * 0.28, s * 0.06);
        ctx.fill();
        break;
      }

      case 'tiger_balm': {
        // 大红圆铁盒清凉油 + 金色五角星/虎纹圈
        ctx.fillStyle = '#e83a25';
        ctx.strokeStyle = '#6e1409';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.42, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.strokeStyle = '#ffd43b';
        ctx.lineWidth = s * 0.055;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.28, 0, Math.PI * 2);
        ctx.stroke();

        ctx.fillStyle = '#ffd43b';
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.12, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'whistle_candy': {
        // 白色环形口哨糖 + 欢快音符
        ctx.fillStyle = '#ffffff';
        ctx.strokeStyle = '#8c650b';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(-s * 0.05, s * 0.04, s * 0.38, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffbe2e';
        ctx.beginPath();
        ctx.arc(-s * 0.05, s * 0.04, s * 0.13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 吹出音符
        ctx.fillStyle = '#ff4757';
        ctx.beginPath();
        ctx.arc(s * 0.32, -s * 0.22, s * 0.09, 0, Math.PI * 2);
        ctx.fill();
        ctx.strokeStyle = '#ff4757';
        ctx.lineWidth = s * 0.06;
        ctx.beginPath();
        ctx.moveTo(s * 0.39, -s * 0.22);
        ctx.lineTo(s * 0.39, -s * 0.46);
        ctx.lineTo(s * 0.5, -s * 0.4);
        ctx.stroke();
        break;
      }

      case 'yo_yo': {
        // 炫酷火焰红溜溜球 + 白棉绳
        ctx.strokeStyle = '#5c1024';
        ctx.lineWidth = s * 0.065;
        ctx.beginPath();
        ctx.moveTo(s * 0.2, -s * 0.2);
        ctx.quadraticCurveTo(s * 0.52, -s * 0.44, s * 0.34, -s * 0.52);
        ctx.stroke();

        ctx.fillStyle = '#f03e68';
        ctx.beginPath();
        ctx.arc(0, s * 0.03, s * 0.4, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 银色轴承耀斑
        ctx.fillStyle = '#ffe066';
        ctx.beginPath();
        ctx.moveTo(0, -s * 0.23);
        ctx.lineTo(s * 0.08, -s * 0.04);
        ctx.lineTo(s * 0.27, 0);
        ctx.lineTo(s * 0.08, s * 0.08);
        ctx.lineTo(0, s * 0.27);
        ctx.lineTo(-s * 0.08, s * 0.08);
        ctx.lineTo(-s * 0.27, 0);
        ctx.lineTo(-s * 0.08, -s * 0.04);
        ctx.closePath();
        ctx.fill();
        break;
      }

      case 'slap_bracelet': {
        // 卷曲橙黄啪啪圈手环
        ctx.strokeStyle = '#753b06';
        ctx.lineWidth = s * 0.15;
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.32, 0.3, Math.PI * 1.85);
        ctx.stroke();

        ctx.strokeStyle = '#ff9f2e';
        ctx.lineWidth = s * 0.09;
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.32, 0.3, Math.PI * 1.85);
        ctx.stroke();

        // 星星徽章头
        ctx.fillStyle = '#ff4757';
        ctx.beginPath();
        ctx.arc(s * 0.28, -s * 0.14, s * 0.15, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'paper_cap_gun': {
        // 八响红塑胶砸炮圈
        ctx.strokeStyle = '#6e110c';
        ctx.lineWidth = s * 0.11;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.3, 0, Math.PI * 2);
        ctx.stroke();

        for (var ci = 0; ci < 8; ci++) {
          var ang = (Math.PI * 2 * ci) / 8;
          var cx = Math.cos(ang) * s * 0.32;
          var cy = Math.sin(ang) * s * 0.32;
          ctx.fillStyle = '#ff382e';
          ctx.beginPath();
          ctx.arc(cx, cy, s * 0.11, 0, Math.PI * 2);
          ctx.fill();
          ctx.fillStyle = '#ffe066';
          ctx.beginPath();
          ctx.arc(cx, cy, s * 0.045, 0, Math.PI * 2);
          ctx.fill();
        }
        break;
      }

      case 'auto_pencil_box': {
        // 蓝色机关文具盒 + 五彩弹射按钮排
        ctx.fillStyle = '#3b95eb';
        ctx.strokeStyle = '#143c66';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.52, -s * 0.3, s * 1.04, s * 0.6, s * 0.12);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#bfe3ff';
        roundRectPath(ctx, -s * 0.42, -s * 0.2, s * 0.52, s * 0.38, s * 0.06);
        ctx.fill();

        // 彩色机关琴键
        var btnColors = ['#ff595e', '#ffca3a', '#8ac926', '#ff924c'];
        for (var bi = 0; bi < 4; bi++) {
          ctx.fillStyle = btnColors[bi];
          ctx.fillRect(s * 0.18, -s * 0.21 + bi * s * 0.11, s * 0.24, s * 0.08);
        }
        break;
      }

      case 'eraser_scented': {
        // 西瓜图案香橡皮 + 蓝色纸套
        ctx.strokeStyle = '#1b5725';
        ctx.lineWidth = s * 0.07;
        // 粉红西瓜肉橡皮
        ctx.fillStyle = '#ff6b81';
        roundRectPath(ctx, -s * 0.36, -s * 0.42, s * 0.72, s * 0.82, s * 0.12);
        ctx.fill();
        ctx.stroke();

        // 下半截绿白纸套
        ctx.fillStyle = '#3dc95b';
        roundRectPath(ctx, -s * 0.38, -s * 0.02, s * 0.76, s * 0.44, s * 0.09);
        ctx.fill();
        ctx.stroke();

        // 西瓜黑籽
        ctx.fillStyle = '#2d1a1e';
        ctx.beginPath();
        ctx.arc(-s * 0.14, -s * 0.22, s * 0.04, 0, Math.PI * 2);
        ctx.arc(s * 0.14, -s * 0.22, s * 0.04, 0, Math.PI * 2);
        ctx.arc(0, -s * 0.31, s * 0.04, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'plasticine_fig': {
        // 白底棕印无花果小袋
        ctx.fillStyle = '#fffdf7';
        ctx.strokeStyle = '#5c462c';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.34, -s * 0.46, s * 0.68, s * 0.88, s * 0.08);
        ctx.fill();
        ctx.stroke();

        ctx.strokeStyle = '#b5442a';
        ctx.lineWidth = s * 0.05;
        ctx.strokeRect(-s * 0.24, -s * 0.34, s * 0.48, s * 0.64);

        ctx.fillStyle = '#9c6f44';
        ctx.beginPath();
        ctx.arc(0, -s * 0.02, s * 0.15, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'mosquito_coil': {
        // 翠绿螺旋蚊香 + 红火星头
        ctx.strokeStyle = '#2d7a1c';
        ctx.lineWidth = s * 0.095;
        ctx.beginPath();
        for (var a = 0; a < Math.PI * 5.3; a += 0.2) {
          var rad = (a / (Math.PI * 5.3)) * s * 0.42;
          var mx = Math.cos(a) * rad;
          var my = Math.sin(a) * rad;
          if (a === 0) ctx.moveTo(mx, my);
          else ctx.lineTo(mx, my);
        }
        ctx.stroke();

        // 燃烧红点
        var endA = Math.PI * 5.25;
        ctx.fillStyle = '#ff3b2e';
        ctx.beginPath();
        ctx.arc(Math.cos(endA) * s * 0.41, Math.sin(endA) * s * 0.41, s * 0.08, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'shuttlecock': {
        // 五彩鸡毛毽子 + 铜底座
        var feathers = [
          [-0.36, -0.38, '#ff4d6d'],
          [-0.12, -0.48, '#ffd166'],
          [0.12, -0.48, '#06d6a0'],
          [0.36, -0.38, '#4cc9f0']
        ];
        ctx.strokeStyle = '#5c1f49';
        ctx.lineWidth = s * 0.055;
        for (var fi = 0; fi < feathers.length; fi++) {
          ctx.fillStyle = feathers[fi][2];
          ctx.beginPath();
          ctx.moveTo(0, s * 0.16);
          ctx.quadraticCurveTo(feathers[fi][0] * s * 1.25, feathers[fi][1] * s * 0.4, feathers[fi][0] * s, feathers[fi][1] * s);
          ctx.quadraticCurveTo(0, -s * 0.08, 0, s * 0.16);
          ctx.fill();
          ctx.stroke();
        }
        // 铜钱底座
        ctx.fillStyle = '#d99326';
        roundRectPath(ctx, -s * 0.24, s * 0.14, s * 0.48, s * 0.2, s * 0.08);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'mini_tv': {
        // 复古兔耳天线大肚彩电 + 彩条屏
        ctx.strokeStyle = '#312652';
        ctx.lineWidth = s * 0.07;
        // 天线
        ctx.beginPath();
        ctx.moveTo(-s * 0.06, -s * 0.28);
        ctx.lineTo(-s * 0.28, -s * 0.5);
        ctx.moveTo(s * 0.06, -s * 0.28);
        ctx.lineTo(s * 0.28, -s * 0.5);
        ctx.stroke();

        // 电视机壳
        ctx.fillStyle = '#7e6bc4';
        roundRectPath(ctx, -s * 0.46, -s * 0.28, s * 0.92, s * 0.68, s * 0.12);
        ctx.fill();
        ctx.stroke();

        // 彩条信号屏
        var tvBars = ['#ffe066', '#4dabf7', '#69db7c', '#ff6b6b'];
        for (var ti = 0; ti < 4; ti++) {
          ctx.fillStyle = tvBars[ti];
          ctx.fillRect(-s * 0.36 + ti * s * 0.14, -s * 0.18, s * 0.14, s * 0.46);
        }
        break;
      }

      case 'yarn_ball': {
        // 红毛线团 + 交叉竹织针
        ctx.strokeStyle = '#7a491d';
        ctx.lineWidth = s * 0.075;
        ctx.beginPath();
        ctx.moveTo(-s * 0.46, -s * 0.42);
        ctx.lineTo(s * 0.46, s * 0.36);
        ctx.moveTo(s * 0.46, -s * 0.42);
        ctx.lineTo(-s * 0.46, s * 0.36);
        ctx.stroke();

        ctx.fillStyle = '#f04369';
        ctx.strokeStyle = '#731429';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.37, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 毛线纹理弧线
        ctx.beginPath();
        ctx.arc(-s * 0.08, -s * 0.05, s * 0.26, -0.6, 1.8);
        ctx.moveTo(-s * 0.28, s * 0.12);
        ctx.quadraticCurveTo(0, -s * 0.12, s * 0.28, s * 0.14);
        ctx.stroke();
        break;
      }

      default: {
        // dried_fish 香辣小鱼仔
        ctx.fillStyle = '#ff922b';
        ctx.strokeStyle = '#692f05';
        ctx.lineWidth = s * 0.07;
        // 鱼尾
        ctx.beginPath();
        ctx.moveTo(-s * 0.26, 0);
        ctx.lineTo(-s * 0.5, -s * 0.22);
        ctx.lineTo(-s * 0.5, s * 0.22);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        // 鱼身
        ctx.beginPath();
        ctx.ellipse(s * 0.06, 0, s * 0.38, s * 0.22, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        // 红辣椒点缀 + 鱼眼
        ctx.fillStyle = '#e03131';
        ctx.beginPath();
        ctx.arc(-s * 0.05, s * 0.06, s * 0.06, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#2b1402';
        ctx.beginPath();
        ctx.arc(s * 0.26, -s * 0.05, s * 0.045, 0, Math.PI * 2);
        ctx.fill();
        break;
      }
    }

    ctx.restore();
  }

  // ==================== 立体 3D 厚涂胶囊离屏纹理缓存系统 ====================
  var spriteCache = {};

  function clearGooseSpriteCache() {
    var keys = Object.keys(spriteCache);
    for (var i = 0; i < keys.length; i++) {
      if (keys[i].indexOf('goose_boss') === 0) {
        delete spriteCache[keys[i]];
      }
    }
  }

  function getItemSprite(itemId, dimmed, skinId) {
    var skinKey = itemId === 'goose_boss' ? (skinId || 'classic') : 'std';
    var key = itemId + '_' + (dimmed ? 'dim' : 'lit') + '_' + skinKey;
    if (spriteCache[key]) {
      return spriteCache[key];
    }

    var item = ITEM_MAP[itemId] || ITEMS_DB[0];
    var size = 148;
    var r = 52;
    var off = document.createElement('canvas');
    off.width = size;
    off.height = size;
    var c = off.getContext('2d');

    c.save();
    c.translate(size / 2, size / 2 - 4);

    // 1. 3D 立体下沿厚度层 (Extruded 3D bottom lip)
    c.save();
    c.translate(0, 8);
    drawTokenShapePath(c, item.shape, r);
    c.fillStyle = item.edge;
    c.fill();
    c.lineWidth = 3.5;
    c.strokeStyle = '#3d1e0a';
    c.stroke();
    c.restore();

    // 2. 物件主正面厚涂胶囊底板
    drawTokenShapePath(c, item.shape, r);
    c.fillStyle = item.bg;
    c.fill();
    c.lineWidth = 4;
    c.strokeStyle = item.border;
    c.stroke();

    // 王牌大白鹅专属金光内圈
    if (item.isBoss) {
      c.save();
      drawTokenShapePath(c, item.shape, r * 0.89);
      c.lineWidth = 2.5;
      c.setLineDash([6, 4]);
      c.strokeStyle = '#ff922b';
      c.stroke();
      c.restore();
    }

    // 3. 顶部果冻高光弧
    c.save();
    drawTokenShapePath(c, item.shape, r * 0.92);
    c.clip();
    c.fillStyle = 'rgba(255, 255, 255, 0.65)';
    c.beginPath();
    c.ellipse(0, -r * 0.72, r * 0.78, r * 0.34, 0, 0, Math.PI * 2);
    c.fill();
    c.restore();

    // 4. 中心高辨识度矢量图标
    drawItemArtwork(c, itemId, r * 0.84, skinKey);

    // 5. 底部迷你高对比标签胶囊 (一眼认出绝不眼花)
    var tagW = r * 1.36;
    var tagH = 20;
    var tagY = r * 0.52;
    roundRectPath(c, -tagW / 2, tagY, tagW, tagH, 10);
    c.fillStyle = item.tagBg;
    c.fill();
    c.lineWidth = 2;
    c.strokeStyle = '#ffffff';
    c.stroke();

    c.fillStyle = '#ffffff';
    c.font = '900 12px "PingFang SC", "Microsoft YaHei", sans-serif';
    c.textAlign = 'center';
    c.textBaseline = 'middle';
    c.fillText(item.shortTag, 0, tagY + tagH / 2 + 0.5);

    // 6. 被上层杂物大面积压住时的柔和半暗遮罩
    if (dimmed) {
      drawTokenShapePath(c, item.shape, r * 1.02);
      c.fillStyle = 'rgba(42, 22, 8, 0.32)';
      c.fill();
    }

    c.restore();
    spriteCache[key] = off;
    return off;
  }

  // ==================== 首页吉祥物 & 通关庆典全身换装大白鹅渲染 ====================
  function drawMascotGoose(ctx, w, h, skinId, timeSec, honkAmt) {
    ctx.clearRect(0, 0, w, h);
    ctx.save();
    var bob = Math.sin(timeSec * 3.6) * 3.5 - (honkAmt || 0) * 8;
    ctx.translate(w / 2, h * 0.62 + bob);
    var s = Math.min(w, h) * 0.44;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';

    // 地面投影
    ctx.fillStyle = 'rgba(110, 62, 20, 0.16)';
    ctx.beginPath();
    ctx.ellipse(0, s * 0.72 - bob * 0.6, s * 0.72, s * 0.18, 0, 0, Math.PI * 2);
    ctx.fill();

    // 皇冠披风后摆
    if (skinId === 'king_crown') {
      ctx.fillStyle = '#e03131';
      ctx.strokeStyle = '#5c110c';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(-s * 0.35, -s * 0.1);
      ctx.lineTo(-s * 0.72, s * 0.56);
      ctx.lineTo(s * 0.72, s * 0.56);
      ctx.lineTo(s * 0.35, -s * 0.1);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }

    // 橙色脚蹼
    ctx.fillStyle = '#ff921c';
    ctx.strokeStyle = '#6e3809';
    ctx.lineWidth = 2.8;
    ctx.beginPath();
    ctx.ellipse(-s * 0.25, s * 0.64, s * 0.18, s * 0.09, -0.15, 0, Math.PI * 2);
    ctx.ellipse(s * 0.25, s * 0.64, s * 0.18, s * 0.09, 0.15, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // 圆滚滚大白肚皮
    ctx.fillStyle = '#ffffff';
    ctx.strokeStyle = '#5c3416';
    ctx.lineWidth = 3.2;
    ctx.beginPath();
    ctx.ellipse(0, s * 0.22, s * 0.58, s * 0.44, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // 东北大花袄马甲
    if (skinId === 'grandma_flower') {
      ctx.save();
      ctx.beginPath();
      ctx.ellipse(0, s * 0.26, s * 0.54, s * 0.36, 0, 0, Math.PI * 2);
      ctx.clip();
      ctx.fillStyle = '#e62e2d';
      ctx.fillRect(-s, -s, s * 2, s * 2);
      ctx.fillStyle = '#37b24d';
      ctx.beginPath();
      ctx.arc(-s * 0.25, s * 0.24, s * 0.12, 0, Math.PI * 2);
      ctx.arc(s * 0.25, s * 0.24, s * 0.12, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#ffec99';
      ctx.beginPath();
      ctx.arc(0, s * 0.26, s * 0.13, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // 扑腾小翅膀
    var wingAng = Math.sin(timeSec * 5.2) * 0.14 + (honkAmt || 0) * 0.55;
    ctx.fillStyle = '#fffcf5';
    ctx.save();
    ctx.translate(-s * 0.5, s * 0.16);
    ctx.rotate(wingAng);
    ctx.beginPath();
    ctx.ellipse(0, 0, s * 0.18, s * 0.3, 0.35, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
    ctx.restore();

    ctx.save();
    ctx.translate(s * 0.5, s * 0.16);
    ctx.rotate(-wingAng);
    ctx.beginPath();
    ctx.ellipse(0, 0, s * 0.18, s * 0.3, -0.35, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
    ctx.restore();

    // 鹅脖子与鹅头
    ctx.fillStyle = '#ffffff';
    roundRectPath(ctx, -s * 0.22, -s * 0.62, s * 0.44, s * 0.68, s * 0.22);
    ctx.fill();
    ctx.stroke();

    ctx.beginPath();
    ctx.arc(0, -s * 0.58, s * 0.34, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // 脖子装扮：红领巾 或 大金链
    if (skinId === 'scarf_student') {
      ctx.fillStyle = '#e82c20';
      ctx.beginPath();
      ctx.moveTo(-s * 0.28, -s * 0.08);
      ctx.lineTo(s * 0.28, -s * 0.08);
      ctx.lineTo(0, s * 0.32);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    } else if (skinId === 'sunglasses_boss') {
      ctx.strokeStyle = '#fab005';
      ctx.lineWidth = 5;
      ctx.beginPath();
      ctx.arc(0, -s * 0.02, s * 0.28, 0.2, Math.PI - 0.2);
      ctx.stroke();
    }

    // 标志性红冠肉瘤
    ctx.fillStyle = '#f03e2f';
    ctx.strokeStyle = '#5c3416';
    ctx.lineWidth = 2.6;
    ctx.beginPath();
    ctx.arc(0, -s * 0.9, s * 0.14, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    // 橙色大扁嘴（叫唤时张嘴）
    var mouthOpen = (honkAmt || 0) * s * 0.1;
    ctx.fillStyle = '#ff921c';
    ctx.beginPath();
    ctx.ellipse(0, -s * 0.48 - mouthOpen * 0.4, s * 0.25, s * 0.11, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
    if (mouthOpen > 0.5) {
      ctx.fillStyle = '#d93829';
      ctx.beginPath();
      ctx.ellipse(0, -s * 0.43, s * 0.15, mouthOpen, 0, 0, Math.PI * 2);
      ctx.fill();
    }

    // 眨眼与腮红
    ctx.fillStyle = '#ffb3c1';
    ctx.beginPath();
    ctx.ellipse(-s * 0.21, -s * 0.53, s * 0.07, s * 0.045, 0, 0, Math.PI * 2);
    ctx.ellipse(s * 0.21, -s * 0.53, s * 0.07, s * 0.045, 0, 0, Math.PI * 2);
    ctx.fill();

    ctx.fillStyle = '#291507';
    ctx.beginPath();
    ctx.arc(-s * 0.15, -s * 0.62, s * 0.05, 0, Math.PI * 2);
    ctx.arc(s * 0.15, -s * 0.62, s * 0.05, 0, Math.PI * 2);
    ctx.fill();

    // 头部专属装扮
    if (skinId === 'sunglasses_boss') {
      ctx.fillStyle = '#1b1f2a';
      roundRectPath(ctx, -s * 0.3, -s * 0.7, s * 0.26, s * 0.15, 4);
      ctx.fill();
      roundRectPath(ctx, s * 0.04, -s * 0.7, s * 0.26, s * 0.15, 4);
      ctx.fill();
      ctx.fillRect(-s * 0.05, -s * 0.65, s * 0.1, 3);
    } else if (skinId === 'scarf_student') {
      ctx.fillStyle = '#ffd43b';
      ctx.beginPath();
      ctx.arc(0, -s * 0.85, s * 0.26, Math.PI, 0);
      ctx.fill();
      ctx.stroke();
    } else if (skinId === 'chef_wok') {
      ctx.fillStyle = '#ffffff';
      roundRectPath(ctx, -s * 0.24, -s * 1.18, s * 0.48, s * 0.34, 10);
      ctx.fill();
      ctx.stroke();
    } else if (skinId === 'cat_ears') {
      ctx.fillStyle = '#ff85a1';
      ctx.beginPath();
      ctx.moveTo(-s * 0.32, -s * 0.76);
      ctx.lineTo(-s * 0.22, -s * 1.08);
      ctx.lineTo(-s * 0.06, -s * 0.86);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(s * 0.32, -s * 0.76);
      ctx.lineTo(s * 0.22, -s * 1.08);
      ctx.lineTo(s * 0.06, -s * 0.86);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    } else if (skinId === 'king_crown') {
      ctx.fillStyle = '#ffd43b';
      ctx.beginPath();
      ctx.moveTo(-s * 0.26, -s * 0.86);
      ctx.lineTo(-s * 0.22, -s * 1.16);
      ctx.lineTo(0, -s * 0.98);
      ctx.lineTo(s * 0.22, -s * 1.16);
      ctx.lineTo(s * 0.26, -s * 0.86);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    } else if (skinId === 'astronaut') {
      ctx.strokeStyle = '#74c0fc';
      ctx.fillStyle = 'rgba(165, 216, 255, 0.28)';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(0, -s * 0.62, s * 0.48, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();
    }

    // 嘎嘎声波特效
    if (honkAmt > 0.15) {
      ctx.fillStyle = '#e63929';
      ctx.font = '900 14px "PingFang SC", sans-serif';
      ctx.fillText('嘎嘎!', s * 0.42, -s * 0.65);
    }

    ctx.restore();
  }

  // ==================== 90年代校门口小卖部 · 动态全景微缩店面渲染 ====================
  function drawShopScene(ctx, w, h, facLevels, timeSec) {
    var lv = facLevels || {};
    ctx.clearRect(0, 0, w, h);
    ctx.save();

    // 1. 怀旧黄昏暖霞天空背景
    var sky = ctx.createLinearGradient(0, 0, 0, h);
    sky.addColorStop(0, lv.video_parlor > 0 ? '#2b1b4d' : '#ffcf87');
    sky.addColorStop(0.62, '#ffefc7');
    sky.addColorStop(1, '#e8cfa4');
    ctx.fillStyle = sky;
    ctx.fillRect(0, 0, w, h);

    // 街道地面砖纹
    ctx.fillStyle = '#d8b480';
    ctx.fillRect(0, h * 0.78, w, h * 0.22);
    ctx.strokeStyle = 'rgba(110, 68, 28, 0.25)';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(0, h * 0.78);
    ctx.lineTo(w, h * 0.78);
    ctx.stroke();

    var shopX = w * 0.14;
    var shopW = w * 0.72;
    var groundY = h * 0.79;

    // 2. 二楼录像厅 (设施 6: video_parlor)
    if (lv.video_parlor > 0) {
      ctx.fillStyle = '#5c3366';
      ctx.strokeStyle = '#2d1436';
      ctx.lineWidth = 2;
      roundRectPath(ctx, shopX + 12, h * 0.08, shopW - 24, h * 0.28, 6);
      ctx.fill();
      ctx.stroke();

      // 霓虹灯窗
      var glow = 0.55 + Math.sin(timeSec * 4) * 0.25;
      ctx.fillStyle = 'rgba(255, 92, 184, ' + glow + ')';
      roundRectPath(ctx, shopX + 26, h * 0.13, shopW - 52, h * 0.16, 4);
      ctx.fill();

      ctx.fillStyle = '#fff5fb';
      ctx.font = '900 11px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('📼 二楼经典港片录像厅 Lv.' + lv.video_parlor, w / 2, h * 0.23);
    } else {
      ctx.save();
      ctx.setLineDash([4, 3]);
      ctx.strokeStyle = 'rgba(125, 75, 32, 0.35)';
      ctx.lineWidth = 1.5;
      roundRectPath(ctx, shopX + 22, h * 0.11, shopW - 44, h * 0.2, 6);
      ctx.stroke();
      ctx.fillStyle = 'rgba(120, 70, 30, 0.55)';
      ctx.font = '700 10px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('二楼待扩建：📼 录像厅', w / 2, h * 0.23);
      ctx.restore();
    }

    // 3. 一楼红砖小卖部主体房屋
    ctx.fillStyle = '#f7e4c3';
    ctx.strokeStyle = '#6e3d19';
    ctx.lineWidth = 2.5;
    roundRectPath(ctx, shopX, h * 0.35, shopW, groundY - h * 0.35, 6);
    ctx.fill();
    ctx.stroke();

    // 红白条纹遮阳篷
    var stripes = 9;
    var sw = (shopW + 12) / stripes;
    for (var i = 0; i < stripes; i++) {
      ctx.fillStyle = i % 2 === 0 ? '#e63e2b' : '#fff9ed';
      roundRectPath(ctx, shopX - 6 + i * sw, h * 0.33, sw + 1, 16, 4);
      ctx.fill();
      ctx.strokeStyle = '#7d2014';
      ctx.lineWidth = 1.2;
      ctx.stroke();
    }

    // 4. 黄金镇店大鹅霓虹招牌 (设施 5: neon_goose_sign)
    if (lv.neon_goose_sign > 0) {
      var pulse = 0.8 + Math.sin(timeSec * 5.5) * 0.2;
      ctx.save();
      ctx.shadowColor = '#ffbe2e';
      ctx.shadowBlur = 10 * pulse;
      ctx.fillStyle = '#3b1806';
      ctx.strokeStyle = '#ffbe2e';
      ctx.lineWidth = 2.5;
      roundRectPath(ctx, w * 0.24, h * 0.24, w * 0.52, 22, 11);
      ctx.fill();
      ctx.stroke();
      ctx.restore();

      ctx.fillStyle = '#ffe066';
      ctx.font = '900 11px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('✨ 🪿 金鹅百货总店 Lv.' + lv.neon_goose_sign + ' ✨', w / 2, h * 0.24 + 15);
    } else {
      ctx.fillStyle = '#8c4b20';
      roundRectPath(ctx, w * 0.3, h * 0.26, w * 0.4, 18, 5);
      ctx.fill();
      ctx.fillStyle = '#ffefd2';
      ctx.font = '800 10px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('校门口小卖部', w / 2, h * 0.26 + 13);
    }

    // 5. 店内深色营业窗口与 玻璃糖果罐柜台 (设施 1: candy_counter)
    ctx.fillStyle = '#522c14';
    roundRectPath(ctx, shopX + 16, h * 0.46, shopW * 0.52, h * 0.28, 4);
    ctx.fill();

    if (lv.candy_counter > 0) {
      // 木柜台 + 彩色玻璃糖果罐
      ctx.fillStyle = '#c77d3b';
      ctx.strokeStyle = '#5c2f0e';
      ctx.lineWidth = 2;
      roundRectPath(ctx, shopX + 12, h * 0.62, shopW * 0.56, h * 0.17, 4);
      ctx.fill();
      ctx.stroke();

      var jarColors = ['#ff6b8b', '#ffd43b', '#69db7c', '#4dabf7'];
      for (var j = 0; j < 4; j++) {
        var jx = shopX + 24 + j * (shopW * 0.125);
        ctx.fillStyle = 'rgba(235, 250, 255, 0.85)';
        ctx.strokeStyle = '#476878';
        ctx.lineWidth = 1.3;
        roundRectPath(ctx, jx, h * 0.51, 16, 17, 4);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = jarColors[j];
        ctx.beginPath();
        ctx.arc(jx + 8, h * 0.59, 5.5, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#e03131';
        ctx.fillRect(jx + 2, h * 0.49, 12, 3.5);
      }
    } else {
      ctx.fillStyle = '#9e6b43';
      ctx.fillRect(shopX + 14, h * 0.65, shopW * 0.54, h * 0.14);
      ctx.fillStyle = '#ffe5bf';
      ctx.font = '700 9px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('待添糖果罐', shopX + 14 + shopW * 0.27, h * 0.74);
    }

    // 6. 街机游戏框体 (设施 4: arcade_cabinet) 位于店铺右侧门廊
    var arcX = shopX + shopW * 0.72;
    if (lv.arcade_cabinet > 0) {
      ctx.fillStyle = '#2b50aa';
      ctx.strokeStyle = '#142554';
      ctx.lineWidth = 2;
      roundRectPath(ctx, arcX, h * 0.48, 36, groundY - h * 0.48, 5);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = Math.floor(timeSec * 4) % 2 === 0 ? '#74c0fc' : '#ffd43b';
      ctx.fillRect(arcX + 5, h * 0.53, 26, 16);
      ctx.fillStyle = '#ff4d4f';
      ctx.beginPath();
      ctx.arc(arcX + 12, h * 0.69, 3, 0, Math.PI * 2);
      ctx.arc(arcX + 23, h * 0.69, 3, 0, Math.PI * 2);
      ctx.fill();
    }

    // 7. 老式冰棍大冰柜 (设施 3: popsicle_freezer) 位于右侧店门前
    if (lv.popsicle_freezer > 0) {
      var fzX = w * 0.74;
      ctx.fillStyle = '#f1f7fc';
      ctx.strokeStyle = '#476582';
      ctx.lineWidth = 2;
      roundRectPath(ctx, fzX, h * 0.61, 56, groundY - h * 0.61 + 4, 5);
      ctx.fill();
      ctx.stroke();
      // 蓝条冰棍贴纸 + 棉被角
      ctx.fillStyle = '#339af0';
      ctx.fillRect(fzX + 4, h * 0.68, 48, 8);
      ctx.fillStyle = '#fff';
      ctx.font = '800 8px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('老冰棍 5毛', fzX + 28, h * 0.68 + 6.5);
    }

    // 8. 门口 1 元摇摇车 (设施 2: rocking_car) 位于左侧门前摇摆！
    if (lv.rocking_car > 0) {
      var carX = w * 0.13;
      var carY = groundY - 8;
      var rockAng = Math.sin(timeSec * 5) * 0.11;
      ctx.save();
      ctx.translate(carX, carY);
      // 底座弹簧台
      ctx.fillStyle = '#7c4d25';
      roundRectPath(ctx, -22, 0, 44, 8, 3);
      ctx.fill();

      ctx.rotate(rockAng);
      ctx.fillStyle = '#ff6b4a';
      ctx.strokeStyle = '#6e1d0b';
      ctx.lineWidth = 2;
      roundRectPath(ctx, -24, -24, 48, 22, 9);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#ffd43b';
      ctx.beginPath();
      ctx.arc(-12, -12, 5, 0, Math.PI * 2);
      ctx.arc(12, -12, 5, 0, Math.PI * 2);
      ctx.fill();

      // 音符飘动
      ctx.fillStyle = '#d6336c';
      ctx.font = '900 11px sans-serif';
      ctx.fillText('♪', 18, -26 - Math.abs(Math.sin(timeSec * 4)) * 6);
      ctx.restore();
    }

    ctx.restore();
  }

  window.GooseItems = {
    THEMES_DB: THEMES_DB,
    GOOSE_SKINS: GOOSE_SKINS,
    ITEMS_DB: ITEMS_DB,
    ITEM_MAP: ITEM_MAP,
    PROVINCES_DB: PROVINCES_DB,
    SHOP_FACILITIES: SHOP_FACILITIES,
    SEASON_PASS_TIERS: SEASON_PASS_TIERS,
    RETRO_ADS: RETRO_ADS,
    getItemSprite: getItemSprite,
    clearGooseSpriteCache: clearGooseSpriteCache,
    drawMascotGoose: drawMascotGoose,
    drawShopScene: drawShopScene,
    roundRectPath: roundRectPath
  };
})();
