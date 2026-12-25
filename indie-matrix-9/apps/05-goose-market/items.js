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
        'orange_soda', 'lemon_soda', 'brick_game', 'haw_flakes',
        'pop_candy', 'whistle_candy', 'auto_pencil_box', 'eraser_scented',
        'peach_candy', 'mint_candy'
      ]
    },
    {
      id: 'grandma_table',
      emoji: '📺',
      shortName: '外婆茶几',
      name: '📺 90年代外婆家茶几',
      vesselName: '大红牡丹搪瓷盆',
      desc: '蒲扇摇啊摇，大红搪瓷盆里装着奶糖、清凉油和老磁带',
      bgTint: ['#ffeedd', '#ffd1b8'],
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
      shortName: '夜市地摊',
      name: '🎪 夜市套圈地摊',
      vesselName: '霓虹蓝大圆盆',
      desc: '十块钱三十个圈！铁皮青蛙、溜溜球和镇店招财鹅等你套中',
      bgTint: ['#eef2ff', '#d5dcff'],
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
      shortName: '猫床底堆',
      name: '🐱 猫主子床底赃物堆',
      vesselName: '藤编藏宝猫窝筐',
      desc: '失踪半年的橡皮、毛线团、玻璃珠和小鱼干全被藏在这儿！',
      bgTint: ['#fff5eb', '#f5d8bd'],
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

  // ==================== 8 款通关解锁招财鹅装扮 ====================
  var GOOSE_SKINS = [
    {
      id: 'classic',
      name: '村口原皮招财鹅',
      unlockLv: 0,
      desc: '经典红冠白肚皮，昂首挺胸巡视整条胡同，店里人气旺旺！'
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
      desc: '用透明泡泡糖吹成宇航头盔，载着童年梦想直冲云霄！'
    }
  ];

  // ==================== 36 种无品牌通用怀旧小卖部图鉴（含 6 种高相似视觉干扰物） ====================
  var ITEMS_DB = [
    {
      id: 'goose_boss',
      name: '镇店招财鹅',
      shortTag: '招财鹅',
      shape: 'round',
      bg: '#fff9ec',
      edge: '#d49b35',
      border: '#ffae19',
      tagBg: '#e63e26',
      isBoss: true,
      desc: '压箱底王牌吉祥物！红冠橙嘴大白肚，抓出全部三只即可满载而归！'
    },
    {
      id: 'crispy_noodle',
      name: '香脆干脆面',
      shortTag: '干脆面',
      shape: 'squircle',
      bg: '#ffe5bf',
      edge: '#b85318',
      border: '#ef7a26',
      tagBg: '#c94c14',
      desc: '先捏碎再撒粉摇匀！当年省下早饭钱买一整箱，只为集齐袋里的闪卡！'
    },
    {
      id: 'bubble_gum',
      name: '草莓泡泡糖',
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
      name: '发条铁皮蛙',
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
      name: '橘子味汽水',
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
      name: '老式手电筒',
      shortTag: '手电筒',
      shape: 'capsuleH',
      bg: '#e0f4e8',
      edge: '#235e46',
      border: '#3d9973',
      tagBg: '#27694e',
      desc: '铁壳装两节一号大电池，夜里往天上一照，坚信自己发出了英雄光束！'
    },
    {
      id: 'brick_game',
      name: '像素小掌机',
      shortTag: '小掌机',
      shape: 'capsuleV',
      bg: '#e5eeff',
      edge: '#294898',
      border: '#4d79e8',
      tagBg: '#2f54b0',
      desc: '号称海量合集黑白液晶屏，哒哒哒的黄色按键声里藏着整个暑假的快乐！'
    },
    {
      id: 'rabbit_candy',
      name: '醇香大奶糖',
      shortTag: '大奶糖',
      shape: 'capsuleH',
      bg: '#fff7e0',
      edge: '#b57b1b',
      border: '#e6a82e',
      tagBg: '#b8760e',
      desc: '奶香糖纸剥开还有一层神奇糯米纸，舌尖含化的甜香温暖了整整三代人！'
    },
    {
      id: 'spicy_strip',
      name: '香辣小辣条',
      shortTag: '小辣条',
      shape: 'squircle',
      bg: '#ffe3dc',
      edge: '#a82214',
      border: '#e8432e',
      tagBg: '#bd2717',
      desc: '红油芝麻香飘半间教室，和同桌一人分一根，就是最铁的过命交情！'
    },
    {
      id: 'enamel_mug',
      name: '怀旧搪瓷杯',
      shortTag: '搪瓷杯',
      shape: 'squircle',
      bg: '#fff5f2',
      edge: '#ad2820',
      border: '#e5483d',
      tagBg: '#c22d24',
      desc: '杯沿磕掉一块瓷也摔不坏，外婆泡热豆浆和冰糖菊花茶的御用神杯！'
    },
    {
      id: 'haw_flakes',
      name: '酸甜山楂片',
      shortTag: '山楂片',
      shape: 'round',
      bg: '#ffe5e8',
      edge: '#9c2839',
      border: '#d9485d',
      tagBg: '#ad2c40',
      desc: '圆圆一筒十小片，总爱假装是武侠剧里的绝世丹药分给小伙伴！'
    },
    {
      id: 'water_rings',
      name: '水中套圈机',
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
      name: '彩色玻璃珠',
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
      name: '噼啪跳跳糖',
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
      name: '小伞巧克力',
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
      name: '复古双轮磁带',
      shortTag: '老磁带',
      shape: 'capsuleH',
      bg: '#eaeef5',
      edge: '#3d4c63',
      border: '#697f9e',
      tagBg: '#465773',
      desc: '磁带松了就拿铅笔插进齿孔转几圈，折叠歌词本被工工整整抄满同学录！'
    },
    {
      id: 'floral_water',
      name: '清凉花露水',
      shortTag: '花露水',
      shape: 'capsuleV',
      bg: '#dffae6',
      edge: '#166e35',
      border: '#29b85b',
      tagBg: '#1a7d3d',
      desc: '经典翠绿玻璃瓶，夏夜凉席上洒几滴清香驱蚊，凉快得裹紧小毛巾被！'
    },
    {
      id: 'tiger_balm',
      name: '薄荷清凉油',
      shortTag: '清凉油',
      shape: 'round',
      bg: '#e2faeb',
      edge: '#166e3a',
      border: '#2cb865',
      tagBg: '#1a7d43',
      desc: '最难抠开的袖珍绿铁盒！蚊子包涂一点、上课犯困抹一点瞬间清醒！'
    },
    {
      id: 'whistle_candy',
      name: '薄荷口哨糖',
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
      name: '炫彩溜溜球',
      shortTag: '溜溜球',
      shape: 'round',
      bg: '#e4f0ff',
      edge: '#1d448f',
      border: '#3b74e6',
      tagBg: '#2453b8',
      desc: '睡眠、遛狗、大风车！校门口耍出一套连招立马收获十几个崇拜眼神！'
    },
    {
      id: 'slap_bracelet',
      name: '彩色啪啪圈',
      shortTag: '啪啪圈',
      shape: 'capsuleH',
      bg: '#e0f7ff',
      edge: '#11688a',
      border: '#24a8d9',
      tagBg: '#167da6',
      desc: '内置薄铁片一掰笔直，往手腕上啪地一拍自动卷紧，上课偷拍被收走一抽屉！'
    },
    {
      id: 'paper_cap_gun',
      name: '节日红响炮',
      shortTag: '红响炮',
      shape: 'round',
      bg: '#ffe1de',
      edge: '#991b14',
      border: '#e33930',
      tagBg: '#b32018',
      desc: '红色塑料小圆圈带八颗火药粒，拿小鹅卵石一砸砰地冒白烟，年味十足！'
    },
    {
      id: 'auto_pencil_box',
      name: '按键文具盒',
      shortTag: '文具盒',
      shape: 'capsuleH',
      bg: '#e3f2ff',
      edge: '#1c578f',
      border: '#3b92e6',
      tagBg: '#2065a6',
      desc: '一排密码按键按下去咔嚓弹出削笔刀、橡皮仓和温度计，课桌上的宝贝机关！'
    },
    {
      id: 'eraser_scented',
      name: '水果香橡皮',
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
      name: '酸甜萝卜丝',
      shortTag: '萝卜丝',
      shape: 'capsuleV',
      bg: '#f7f3eb',
      edge: '#6e583b',
      border: '#a88960',
      tagBg: '#7d6443',
      desc: '一毛钱小小白色印花袋，酸甜白霜丝一根一根抿着吃，越嚼越有回味！'
    },
    {
      id: 'mosquito_coil',
      name: '螺旋老蚊香',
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
      name: '五彩花毽子',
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
      name: '天线小彩电',
      shortTag: '小彩电',
      shape: 'squircle',
      bg: '#ebe8f5',
      edge: '#473c6e',
      border: '#7968b8',
      tagBg: '#534680',
      desc: '头顶两根兔耳天线，画面出雪花只要往电视顶上拍两巴掌就奇迹般清晰！'
    },
    {
      id: 'yarn_ball',
      name: '暖心毛线团',
      shortTag: '毛线团',
      shape: 'round',
      bg: '#f2e8ff',
      edge: '#5a2b8c',
      border: '#9055db',
      tagBg: '#6c34b0',
      desc: '插着两根光滑竹针织毛衣，一不留神就被小橘猫踢进床底滚成一团乱麻！'
    },
    {
      id: 'dried_fish',
      name: '香辣小鱼干',
      shortTag: '小鱼干',
      shape: 'capsuleH',
      bg: '#ffeed9',
      edge: '#9c4e14',
      border: '#e6802e',
      tagBg: '#b55b18',
      desc: '金黄铝箔小包封装整条香辣小鱼干，连家里猫主子闻见都要喵喵讨食！'
    },
    // ==================== 6 种外观相似视觉干扰物 ====================
    {
      id: 'lemon_soda',
      name: '柠檬味汽水',
      shortTag: '柠檬水',
      shape: 'capsuleV',
      bg: '#fff8d4',
      edge: '#b88b0b',
      border: '#f0c419',
      tagBg: '#c98e08',
      desc: '和橘子汽水并排摆在冰水桶里的柠檬汽水！瓶身瘦高金黄，眼花可容易拿错！'
    },
    {
      id: 'mint_candy',
      name: '冰爽薄荷糖',
      shortTag: '薄荷糖',
      shape: 'capsuleH',
      bg: '#f5fbe8',
      edge: '#6b8c23',
      border: '#9ec940',
      tagBg: '#6e941f',
      desc: '同样是两头拧花的经典糖纸包！奶白糖身配青柠薄荷条，跟大奶糖摆一起最考眼力！'
    },
    {
      id: 'peach_candy',
      name: '水蜜桃软糖',
      shortTag: '桃软糖',
      shape: 'squircle',
      bg: '#ffe6ec',
      edge: '#b5385c',
      border: '#f0678e',
      tagBg: '#cf426a',
      desc: '粉嘟嘟的方形水蜜桃软糖，远远一看差点以为是草莓泡泡糖！'
    },
    {
      id: 'plum_flakes',
      name: '话梅小圆片',
      shortTag: '话梅片',
      shape: 'round',
      bg: '#ffece6',
      edge: '#912816',
      border: '#de553b',
      tagBg: '#b53822',
      desc: '酸咸回甘的小圆片糖饼，和山楂片一样圆滚滚堆在竹筐里让人傻傻分不清！'
    },
    {
      id: 'spinning_top',
      name: '木纹老陀螺',
      shortTag: '老陀螺',
      shape: 'round',
      bg: '#e8efff',
      edge: '#2d4682',
      border: '#5c7cd6',
      tagBg: '#3955a3',
      desc: '彩漆老陀螺，绳子一抽在水泥地上嗡嗡打转，圆盘造型酷似溜溜球！'
    },
    {
      id: 'retro_radio',
      name: '袖珍收音机',
      shortTag: '收音机',
      shape: 'capsuleH',
      bg: '#ececf2',
      edge: '#474c5e',
      border: '#727994',
      tagBg: '#4c5266',
      desc: '爷爷兜里的小巧便携收音机，横方造型和旋钮跟老磁带放在一起最容易看混！'
    }
  ];

  // ==================== 全国省份战力榜配置 ====================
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
      desc: '摆满大奶糖、口哨糖与草莓泡泡糖的木框玻璃柜台，放学小学生的第一站！',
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
      desc: '投币叮咚一响整条巷子最靓的仔，门前欢声笑语全天候自动揽客！',
      perkShort: '颠筐冷却缩短/加次',
      perkDetail: function (lv) {
        var reduce = ((lv <= 0 ? 1 : lv) * 0.35).toFixed(2);
        var extra = lv >= 4 ? ' + 每关免费颠筐上限 +1 次' : '（Lv.4 解锁颠筐 +1 次）';
        return '永久特权：局内「👋 颠筐」冷却缩短 ' + reduce + ' 秒' + extra;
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
      desc: '厚棉被盖着的卧式白冰柜，揭开冒着白气，山楂冰棍与甜牛奶冰砖日销百根！',
      perkShort: '开局限时延长',
      perkDetail: function (lv) {
        var bonusSec = (lv <= 0 ? 1 : lv) * 3;
        return '永久特权：每局关卡倒计时额外延长 +' + bonusSec + ' 秒';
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
      desc: '经典像素清版与格斗摇杆搓出火星子，围观同学里三层外三层！',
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
      name: '黄金镇店招财鹅招牌',
      baseCost: 760,
      costScale: 1.85,
      maxLv: 5,
      incomePerMin: [0, 98, 215, 360, 530, 740],
      desc: '夜幕降临金光闪耀半条街！镇店招财鹅亲自代言的校门口地标招牌！',
      perkShort: '招财鹅金光+通关币',
      perkDetail: function (lv) {
        var clearCoin = (lv <= 0 ? 1 : lv) * 35;
        return '永久特权：压箱底招财鹅泛起霓虹金光 + 通关额外奖 +' + clearCoin + ' 🪙';
      }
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
      desc: '二楼雅座循环放映武侠与喜剧经典老电影，小卖部晋升街坊文化客厅！',
      perkShort: '订单赏金+大亨分红',
      perkDetail: function (lv) {
        var effLv = lv <= 0 ? 1 : lv;
        var tipPct = effLv * 15;
        var clearBonus = effLv * 50;
        return '永久特权：街坊订单小费 +' + tipPct + '% + 通关分红 +' + clearBonus + ' 🪙';
      }
    }
  ];

  // ==================== 🎟️ 童年小卖部通行证（Lv.1 ~ Lv.15 双轨制） ====================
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

  // ==================== 3秒模拟激励视频怀旧小剧场文案（100%去品牌化） ====================
  var RETRO_ADS = [
    {
      icon: '🍜',
      title: '香脆干脆面 · 收集趣味闪卡！',
      desc: '先捏碎，再撒粉，摇一摇香脆一整天，看看今天能拆出哪张闪卡！'
    },
    {
      icon: '🍬',
      title: '醇香大奶糖 · 童年甜蜜滋味！',
      desc: '浓浓奶香化不开，过年揣满两口袋，全胡同小孩都馋哭啦！'
    },
    {
      icon: '🫧',
      title: '草莓泡泡糖 · 挑战大泡泡冠军！',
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

  // ==================== 36 种无品牌怀旧物件厚涂风高辨识度矢量图标 ====================
  function drawItemArtwork(ctx, itemId, s, skinId) {
    ctx.save();
    ctx.translate(0, -s * 0.13);
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';

    switch (itemId) {
      case 'goose_boss': {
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

        ctx.fillStyle = '#f03e2f';
        ctx.beginPath();
        ctx.arc(0, -s * 0.44, s * 0.13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ff921c';
        ctx.beginPath();
        ctx.ellipse(0, -s * 0.08, s * 0.22, s * 0.1, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#2d1606';
        ctx.beginPath();
        ctx.arc(-s * 0.12, -s * 0.2, s * 0.045, 0, Math.PI * 2);
        ctx.arc(s * 0.12, -s * 0.2, s * 0.045, 0, Math.PI * 2);
        ctx.fill();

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
        // 原创暖橙零食袋 + 波浪面饼图标（无品牌卡通脸）
        ctx.fillStyle = '#ff7b24';
        ctx.strokeStyle = '#6e2c07';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.44, -s * 0.46, s * 0.88, s * 0.88, s * 0.14);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffd447';
        ctx.fillRect(-s * 0.4, -s * 0.43, s * 0.8, s * 0.14);

        // 金黄波浪面饼
        ctx.fillStyle = '#ffe184';
        roundRectPath(ctx, -s * 0.28, -s * 0.18, s * 0.56, s * 0.44, s * 0.1);
        ctx.fill();
        ctx.strokeStyle = '#9c4b0e';
        ctx.lineWidth = s * 0.05;
        ctx.beginPath();
        ctx.moveTo(-s * 0.2, -s * 0.04);
        ctx.quadraticCurveTo(-s * 0.08, -s * 0.14, 0, -s * 0.04);
        ctx.quadraticCurveTo(s * 0.08, s * 0.06, s * 0.2, -s * 0.04);
        ctx.moveTo(-s * 0.2, s * 0.12);
        ctx.quadraticCurveTo(-s * 0.08, s * 0.02, 0, s * 0.12);
        ctx.quadraticCurveTo(s * 0.08, s * 0.22, s * 0.2, s * 0.12);
        ctx.stroke();
        break;
      }

      case 'bubble_gum': {
        ctx.fillStyle = '#ff5c9e';
        ctx.strokeStyle = '#7d1742';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.42, -s * 0.34, s * 0.84, s * 0.68, s * 0.16);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ff8fbc';
        ctx.beginPath();
        ctx.arc(-s * 0.46, 0, s * 0.13, 0, Math.PI * 2);
        ctx.arc(s * 0.46, 0, s * 0.13, 0, Math.PI * 2);
        ctx.fill();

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

      case 'peach_candy': {
        // 视觉干扰物：水蜜桃方形软糖（与草莓泡泡糖近似轮廓和粉调）
        ctx.fillStyle = '#ff85a2';
        ctx.strokeStyle = '#7a1f3d';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.4, -s * 0.34, s * 0.8, s * 0.68, s * 0.18);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffb3c6';
        ctx.beginPath();
        ctx.arc(-s * 0.44, 0, s * 0.11, 0, Math.PI * 2);
        ctx.arc(s * 0.44, 0, s * 0.11, 0, Math.PI * 2);
        ctx.fill();

        // 水蜜桃心与小绿叶
        ctx.fillStyle = '#ffd0d9';
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.22, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#40c057';
        ctx.beginPath();
        ctx.ellipse(s * 0.12, -s * 0.2, s * 0.12, s * 0.06, -0.5, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'tin_frog': {
        ctx.strokeStyle = '#174f2b';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#ffd038';
        ctx.beginPath();
        ctx.arc(s * 0.44, -s * 0.06, s * 0.13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#33c468';
        ctx.beginPath();
        ctx.ellipse(0, s * 0.05, s * 0.42, s * 0.32, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#d9f99d';
        ctx.beginPath();
        ctx.ellipse(0, s * 0.12, s * 0.25, s * 0.16, 0, 0, Math.PI * 2);
        ctx.fill();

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
        ctx.strokeStyle = '#7a3805';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#ff921c';
        roundRectPath(ctx, -s * 0.26, -s * 0.12, s * 0.52, s * 0.58, s * 0.16);
        ctx.fill();
        ctx.stroke();
        roundRectPath(ctx, -s * 0.13, -s * 0.46, s * 0.26, s * 0.38, s * 0.07);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#e63929';
        roundRectPath(ctx, -s * 0.17, -s * 0.54, s * 0.34, s * 0.11, s * 0.05);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#fff8eb';
        ctx.fillRect(-s * 0.22, s * 0.06, s * 0.44, s * 0.2);
        ctx.fillStyle = '#ff6b1a';
        ctx.beginPath();
        ctx.arc(0, s * 0.16, s * 0.08, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'lemon_soda': {
        // 视觉干扰物：柠檬味汽水（与橘子味汽水近似玻璃瓶造型）
        ctx.strokeStyle = '#785a06';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#ffd43b';
        roundRectPath(ctx, -s * 0.26, -s * 0.12, s * 0.52, s * 0.58, s * 0.16);
        ctx.fill();
        ctx.stroke();
        roundRectPath(ctx, -s * 0.13, -s * 0.46, s * 0.26, s * 0.38, s * 0.07);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#2f9e44';
        roundRectPath(ctx, -s * 0.17, -s * 0.54, s * 0.34, s * 0.11, s * 0.05);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#fffdf0';
        ctx.fillRect(-s * 0.22, s * 0.06, s * 0.44, s * 0.2);
        ctx.fillStyle = '#f59f00';
        ctx.beginPath();
        ctx.ellipse(0, s * 0.16, s * 0.1, s * 0.07, 0.3, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'flashlight': {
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

        ctx.fillStyle = '#dce5ed';
        roundRectPath(ctx, s * 0.1, -s * 0.26, s * 0.22, s * 0.46, s * 0.07);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'brick_game': {
        // 像素小掌机 + 原创点阵笑脸/柱状图（不画受版权争议方阵块）
        ctx.fillStyle = '#4776eb';
        ctx.strokeStyle = '#1b3375';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.36, -s * 0.5, s * 0.72, s * 0.96, s * 0.13);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#b9d8a7';
        roundRectPath(ctx, -s * 0.25, -s * 0.4, s * 0.5, s * 0.42, s * 0.06);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#2d4722';
        ctx.fillRect(-s * 0.16, -s * 0.26, s * 0.09, s * 0.18);
        ctx.fillRect(-s * 0.04, -s * 0.32, s * 0.09, s * 0.24);
        ctx.fillRect(s * 0.08, -s * 0.2, s * 0.09, s * 0.12);

        ctx.fillStyle = '#ffd238';
        ctx.beginPath();
        ctx.arc(-s * 0.15, s * 0.22, s * 0.09, 0, Math.PI * 2);
        ctx.arc(s * 0.16, s * 0.18, s * 0.11, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'rabbit_candy': {
        // 原创醇香大奶糖：金黄扭结糖纸 + 奶滴徽章（非蓝白兔耳包装）
        ctx.strokeStyle = '#754608';
        ctx.lineWidth = s * 0.065;
        ctx.fillStyle = '#f5b83d';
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

        ctx.fillStyle = '#fff9eb';
        roundRectPath(ctx, -s * 0.35, -s * 0.25, s * 0.7, s * 0.5, s * 0.16);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#f08c00';
        ctx.fillRect(-s * 0.33, s * 0.08, s * 0.66, s * 0.1);
        ctx.fillStyle = '#ffd43b';
        ctx.beginPath();
        ctx.arc(0, -s * 0.06, s * 0.11, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'mint_candy': {
        // 视觉干扰物：冰爽薄荷糖（与大奶糖同样拧花糖纸包）
        ctx.strokeStyle = '#4c6614';
        ctx.lineWidth = s * 0.065;
        ctx.fillStyle = '#94d82d';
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

        ctx.fillStyle = '#fffcf0';
        roundRectPath(ctx, -s * 0.35, -s * 0.25, s * 0.7, s * 0.5, s * 0.16);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#74b816';
        ctx.fillRect(-s * 0.33, s * 0.08, s * 0.66, s * 0.1);
        ctx.fillStyle = '#51cf66';
        ctx.beginPath();
        ctx.ellipse(0, -s * 0.06, s * 0.12, s * 0.07, -0.35, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'spicy_strip': {
        ctx.strokeStyle = '#6e1108';
        ctx.lineWidth = s * 0.065;
        var offsets = [-0.22, 0, 0.22];
        for (var li = 0; li < 3; li++) {
          ctx.fillStyle = li === 1 ? '#f04426' : '#d62e15';
          roundRectPath(ctx, offsets[li] * s - s * 0.11, -s * 0.44, s * 0.22, s * 0.84, s * 0.09);
          ctx.fill();
          ctx.stroke();
        }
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
        // 复古红边搪瓷杯 + 红牡丹花徽（去商标符号）
        ctx.strokeStyle = '#7d1b14';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(s * 0.34, s * 0.02, s * 0.18, -Math.PI * 0.5, Math.PI * 0.5);
        ctx.stroke();

        ctx.fillStyle = '#fffdf9';
        roundRectPath(ctx, -s * 0.36, -s * 0.36, s * 0.68, s * 0.76, s * 0.1);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#e03126';
        ctx.fillRect(-s * 0.38, -s * 0.4, s * 0.72, s * 0.12);
        ctx.fillRect(-s * 0.34, s * 0.24, s * 0.64, s * 0.09);

        // 五瓣红花饰
        ctx.fillStyle = '#f03e3e';
        for (var p = 0; p < 5; p++) {
          var pa = (p * Math.PI * 2) / 5;
          ctx.beginPath();
          ctx.arc(-s * 0.02 + Math.cos(pa) * s * 0.08, -s * 0.02 + Math.sin(pa) * s * 0.08, s * 0.065, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.fillStyle = '#ffd43b';
        ctx.beginPath();
        ctx.arc(-s * 0.02, -s * 0.02, s * 0.055, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'haw_flakes': {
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

      case 'plum_flakes': {
        // 视觉干扰物：话梅小圆片（与山楂片同样三片叠圆，暖柿红话梅色）
        ctx.strokeStyle = '#6e1d0e';
        ctx.lineWidth = s * 0.065;
        var pCenters = [
          [-0.16, 0.14, '#db5038'],
          [0.16, 0.1, '#eb6248'],
          [-0.02, -0.14, '#f5765c']
        ];
        for (var pi = 0; pi < pCenters.length; pi++) {
          ctx.fillStyle = pCenters[pi][2];
          ctx.beginPath();
          ctx.arc(pCenters[pi][0] * s, pCenters[pi][1] * s, s * 0.26, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
        }
        ctx.fillStyle = '#fff5ed';
        ctx.beginPath();
        ctx.arc(-s * 0.02, -s * 0.14, s * 0.07, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'water_rings': {
        ctx.fillStyle = '#4ad2f5';
        ctx.strokeStyle = '#11586e';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.44, -s * 0.4, s * 0.88, s * 0.78, s * 0.18);
        ctx.fill();
        ctx.stroke();

        ctx.strokeStyle = '#ffffff';
        ctx.lineWidth = s * 0.05;
        ctx.beginPath();
        ctx.moveTo(-s * 0.18, s * 0.18);
        ctx.lineTo(-s * 0.18, -s * 0.14);
        ctx.moveTo(s * 0.18, s * 0.18);
        ctx.lineTo(s * 0.18, -s * 0.14);
        ctx.stroke();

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
        ctx.fillStyle = '#5ef2db';
        ctx.strokeStyle = '#0f5c4f';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.42, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ff6b6b';
        ctx.beginPath();
        ctx.ellipse(0, 0, s * 0.28, s * 0.1, 0.6, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#339af0';
        ctx.beginPath();
        ctx.ellipse(0, 0, s * 0.28, s * 0.1, -0.7, 0, Math.PI * 2);
        ctx.fill();

        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(-s * 0.15, -s * 0.16, s * 0.1, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'pop_candy': {
        ctx.fillStyle = '#9c4df5';
        ctx.strokeStyle = '#471580';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.42, -s * 0.42, s * 0.84, s * 0.82, s * 0.14);
        ctx.fill();
        ctx.stroke();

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
        ctx.strokeStyle = '#5c2b12';
        ctx.lineWidth = s * 0.075;
        ctx.beginPath();
        ctx.moveTo(0, 0);
        ctx.lineTo(0, s * 0.32);
        ctx.arc(-s * 0.1, s * 0.32, s * 0.1, 0, Math.PI);
        ctx.stroke();

        ctx.fillStyle = '#8c4620';
        ctx.beginPath();
        ctx.moveTo(0, -s * 0.46);
        ctx.lineTo(-s * 0.42, s * 0.06);
        ctx.lineTo(s * 0.42, s * 0.06);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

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
        ctx.fillStyle = '#576b8a';
        ctx.strokeStyle = '#232e40';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.5, -s * 0.34, s * 1.0, s * 0.68, s * 0.1);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffe082';
        ctx.fillRect(-s * 0.4, -s * 0.24, s * 0.8, s * 0.34);

        ctx.fillStyle = '#ffffff';
        ctx.beginPath();
        ctx.arc(-s * 0.2, -s * 0.07, s * 0.11, 0, Math.PI * 2);
        ctx.arc(s * 0.2, -s * 0.07, s * 0.11, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'retro_radio': {
        // 视觉干扰物：袖珍收音机（炭灰机壳+暖黄刻度屏+红指针+大喇叭）
        ctx.fillStyle = '#596075';
        ctx.strokeStyle = '#252936';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.moveTo(-s * 0.35, -s * 0.34);
        ctx.lineTo(-s * 0.48, -s * 0.52);
        ctx.stroke();

        roundRectPath(ctx, -s * 0.48, -s * 0.34, s * 0.96, s * 0.68, s * 0.12);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffe599';
        ctx.fillRect(-s * 0.38, -s * 0.24, s * 0.46, s * 0.32);
        ctx.fillStyle = '#e03131';
        ctx.fillRect(-s * 0.18, -s * 0.24, s * 0.06, s * 0.32);

        ctx.fillStyle = '#2d3240';
        ctx.beginPath();
        ctx.arc(s * 0.24, -s * 0.04, s * 0.15, 0, Math.PI * 2);
        ctx.fill();
        ctx.strokeStyle = '#dfe4ed';
        ctx.stroke();
        break;
      }

      case 'floral_water': {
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

        ctx.fillStyle = '#d8f5a2';
        roundRectPath(ctx, -s * 0.16, s * 0.02, s * 0.32, s * 0.28, s * 0.06);
        ctx.fill();
        break;
      }

      case 'tiger_balm': {
        ctx.fillStyle = '#28a85c';
        ctx.strokeStyle = '#0f4f28';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.42, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ffe066';
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.27, 0, Math.PI * 2);
        ctx.fill();

        ctx.fillStyle = '#e03131';
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.12, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'whistle_candy': {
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
        ctx.strokeStyle = '#143066';
        ctx.lineWidth = s * 0.065;
        ctx.beginPath();
        ctx.moveTo(s * 0.2, -s * 0.2);
        ctx.quadraticCurveTo(s * 0.52, -s * 0.44, s * 0.34, -s * 0.52);
        ctx.stroke();

        ctx.fillStyle = '#3b74e6';
        ctx.beginPath();
        ctx.arc(0, s * 0.03, s * 0.4, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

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

      case 'spinning_top': {
        // 视觉干扰物：木纹老陀螺（蓝紫圆盘+金环，与炫彩溜溜球形成干扰对）
        ctx.strokeStyle = '#1e2f5c';
        ctx.lineWidth = s * 0.065;
        ctx.fillStyle = '#5c7cd6';
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.39, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.strokeStyle = '#ffe066';
        ctx.lineWidth = s * 0.06;
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.24, 0, Math.PI * 2);
        ctx.stroke();

        ctx.fillStyle = '#ff922b';
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.1, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'slap_bracelet': {
        ctx.strokeStyle = '#0f546e';
        ctx.lineWidth = s * 0.15;
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.32, 0.3, Math.PI * 1.85);
        ctx.stroke();

        ctx.strokeStyle = '#24a8d9';
        ctx.lineWidth = s * 0.09;
        ctx.beginPath();
        ctx.arc(0, s * 0.02, s * 0.32, 0.3, Math.PI * 1.85);
        ctx.stroke();

        ctx.fillStyle = '#ff6b6b';
        ctx.beginPath();
        ctx.arc(s * 0.28, -s * 0.14, s * 0.15, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'paper_cap_gun': {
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
        ctx.fillStyle = '#3b95eb';
        ctx.strokeStyle = '#143c66';
        ctx.lineWidth = s * 0.07;
        roundRectPath(ctx, -s * 0.52, -s * 0.3, s * 1.04, s * 0.6, s * 0.12);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#bfe3ff';
        roundRectPath(ctx, -s * 0.42, -s * 0.2, s * 0.52, s * 0.38, s * 0.06);
        ctx.fill();

        var btnColors = ['#ff595e', '#ffca3a', '#8ac926', '#ff924c'];
        for (var bi = 0; bi < 4; bi++) {
          ctx.fillStyle = btnColors[bi];
          ctx.fillRect(s * 0.18, -s * 0.21 + bi * s * 0.11, s * 0.24, s * 0.08);
        }
        break;
      }

      case 'eraser_scented': {
        ctx.strokeStyle = '#1b5725';
        ctx.lineWidth = s * 0.07;
        ctx.fillStyle = '#ff6b81';
        roundRectPath(ctx, -s * 0.36, -s * 0.42, s * 0.72, s * 0.82, s * 0.12);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#3dc95b';
        roundRectPath(ctx, -s * 0.38, -s * 0.02, s * 0.76, s * 0.44, s * 0.09);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#2d1a1e';
        ctx.beginPath();
        ctx.arc(-s * 0.14, -s * 0.22, s * 0.04, 0, Math.PI * 2);
        ctx.arc(s * 0.14, -s * 0.22, s * 0.04, 0, Math.PI * 2);
        ctx.arc(0, -s * 0.31, s * 0.04, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'plasticine_fig': {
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

        var endA = Math.PI * 5.25;
        ctx.fillStyle = '#ff3b2e';
        ctx.beginPath();
        ctx.arc(Math.cos(endA) * s * 0.41, Math.sin(endA) * s * 0.41, s * 0.08, 0, Math.PI * 2);
        ctx.fill();
        break;
      }

      case 'shuttlecock': {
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
        ctx.fillStyle = '#d99326';
        roundRectPath(ctx, -s * 0.24, s * 0.14, s * 0.48, s * 0.2, s * 0.08);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case 'mini_tv': {
        ctx.strokeStyle = '#312652';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.moveTo(-s * 0.06, -s * 0.28);
        ctx.lineTo(-s * 0.28, -s * 0.5);
        ctx.moveTo(s * 0.06, -s * 0.28);
        ctx.lineTo(s * 0.28, -s * 0.5);
        ctx.stroke();

        ctx.fillStyle = '#7e6bc4';
        roundRectPath(ctx, -s * 0.46, -s * 0.28, s * 0.92, s * 0.68, s * 0.12);
        ctx.fill();
        ctx.stroke();

        var tvBars = ['#ffe066', '#4dabf7', '#69db7c', '#ff6b6b'];
        for (var ti = 0; ti < 4; ti++) {
          ctx.fillStyle = tvBars[ti];
          ctx.fillRect(-s * 0.36 + ti * s * 0.14, -s * 0.18, s * 0.14, s * 0.46);
        }
        break;
      }

      case 'yarn_ball': {
        ctx.strokeStyle = '#5c3d1e';
        ctx.lineWidth = s * 0.075;
        ctx.beginPath();
        ctx.moveTo(-s * 0.46, -s * 0.42);
        ctx.lineTo(s * 0.46, s * 0.36);
        ctx.moveTo(s * 0.46, -s * 0.42);
        ctx.lineTo(-s * 0.46, s * 0.36);
        ctx.stroke();

        ctx.fillStyle = '#9055db';
        ctx.strokeStyle = '#3f1973';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.arc(0, 0, s * 0.37, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(-s * 0.08, -s * 0.05, s * 0.26, -0.6, 1.8);
        ctx.moveTo(-s * 0.28, s * 0.12);
        ctx.quadraticCurveTo(0, -s * 0.12, s * 0.28, s * 0.14);
        ctx.stroke();
        break;
      }

      default: {
        ctx.fillStyle = '#ff922b';
        ctx.strokeStyle = '#692f05';
        ctx.lineWidth = s * 0.07;
        ctx.beginPath();
        ctx.moveTo(-s * 0.26, 0);
        ctx.lineTo(-s * 0.5, -s * 0.22);
        ctx.lineTo(-s * 0.5, s * 0.22);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        ctx.beginPath();
        ctx.ellipse(s * 0.06, 0, s * 0.38, s * 0.22, 0, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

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

  // ==================== 立体 2.5D 厚涂胶囊离屏纹理缓存系统 ====================
  var spriteCache = {};

  function clearGooseSpriteCache() {
    var keys = Object.keys(spriteCache);
    for (var i = 0; i < keys.length; i++) {
      if (keys[i].indexOf('goose_boss') === 0) {
        delete spriteCache[keys[i]];
      }
    }
  }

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

  function getItemSprite(itemId, dimmed, skinId) {
    var skinKey = itemId === 'goose_boss' ? (skinId || 'classic') : 'std';
    var key = itemId + '_' + (dimmed ? 'dim' : 'lit') + '_' + skinKey;
    if (spriteCache[key]) {
      return spriteCache[key];
    }

    var item = ITEM_MAP[itemId] || ITEMS_DB[0];
    var asp = ITEM_ASPECT[itemId] || [1.0, 1.0];
    var size = 148;
    var r = 52;
    var off = document.createElement('canvas');
    off.width = size;
    off.height = size;
    var c = off.getContext('2d');

    // 纯真实剪影本体（彻底取消统一圆角白底牌与正面汉字胶囊，50ms前注意靠轮廓与材质区分）
    c.save();
    c.translate(size / 2, size / 2);
    c.shadowColor = 'rgba(40, 18, 6, 0.30)';
    c.shadowBlur = 6;
    c.shadowOffsetX = 0;
    c.shadowOffsetY = 4;
    var drawS = r * (asp[0] > 1.15 || asp[1] > 1.1 ? 1.18 : 1.12);
    drawItemArtwork(c, itemId, drawS, skinKey);
    c.restore();

    // 真实材质表面微高光（糖纸/玻璃瓶/锡箔/铁盒）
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
      c.fillStyle = 'rgba(255,255,255,0.34)';
      c.fillRect(-10, -size * 0.6, 12, size * 1.2);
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

  // ==================== 首页吉祥物 & 通关庆典全身换装招财鹅渲染 ====================
  function drawMascotGoose(ctx, w, h, skinId, timeSec, honkAmt) {
    ctx.clearRect(0, 0, w, h);
    ctx.save();
    var bob = Math.sin(timeSec * 3.6) * 3.5 - (honkAmt || 0) * 8;
    ctx.translate(w / 2, h * 0.62 + bob);
    var s = Math.min(w, h) * 0.44;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';

    ctx.fillStyle = 'rgba(110, 62, 20, 0.16)';
    ctx.beginPath();
    ctx.ellipse(0, s * 0.72 - bob * 0.6, s * 0.72, s * 0.18, 0, 0, Math.PI * 2);
    ctx.fill();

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

    ctx.fillStyle = '#ff921c';
    ctx.strokeStyle = '#6e3809';
    ctx.lineWidth = 2.8;
    ctx.beginPath();
    ctx.ellipse(-s * 0.25, s * 0.64, s * 0.18, s * 0.09, -0.15, 0, Math.PI * 2);
    ctx.ellipse(s * 0.25, s * 0.64, s * 0.18, s * 0.09, 0.15, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

    ctx.fillStyle = '#ffffff';
    ctx.strokeStyle = '#5c3416';
    ctx.lineWidth = 3.2;
    ctx.beginPath();
    ctx.ellipse(0, s * 0.22, s * 0.58, s * 0.44, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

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

    ctx.fillStyle = '#ffffff';
    roundRectPath(ctx, -s * 0.22, -s * 0.62, s * 0.44, s * 0.68, s * 0.22);
    ctx.fill();
    ctx.stroke();

    ctx.beginPath();
    ctx.arc(0, -s * 0.58, s * 0.34, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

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

    ctx.fillStyle = '#f03e2f';
    ctx.strokeStyle = '#5c3416';
    ctx.lineWidth = 2.6;
    ctx.beginPath();
    ctx.arc(0, -s * 0.9, s * 0.14, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();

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

    var sky = ctx.createLinearGradient(0, 0, 0, h);
    sky.addColorStop(0, lv.video_parlor > 0 ? '#2b1b4d' : '#ffcf87');
    sky.addColorStop(0.62, '#ffefc7');
    sky.addColorStop(1, '#e8cfa4');
    ctx.fillStyle = sky;
    ctx.fillRect(0, 0, w, h);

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

    if (lv.video_parlor > 0) {
      ctx.fillStyle = '#5c3366';
      ctx.strokeStyle = '#2d1436';
      ctx.lineWidth = 2;
      roundRectPath(ctx, shopX + 12, h * 0.08, shopW - 24, h * 0.28, 6);
      ctx.fill();
      ctx.stroke();

      var glow = 0.55 + Math.sin(timeSec * 4) * 0.25;
      ctx.fillStyle = 'rgba(255, 92, 184, ' + glow + ')';
      roundRectPath(ctx, shopX + 26, h * 0.13, shopW - 52, h * 0.16, 4);
      ctx.fill();

      ctx.fillStyle = '#fff5fb';
      ctx.font = '900 11px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('📼 二楼怀旧放映室 Lv.' + lv.video_parlor, w / 2, h * 0.23);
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
      ctx.fillText('二楼待扩建：📼 怀旧放映室', w / 2, h * 0.23);
      ctx.restore();
    }

    ctx.fillStyle = '#f7e4c3';
    ctx.strokeStyle = '#6e3d19';
    ctx.lineWidth = 2.5;
    roundRectPath(ctx, shopX, h * 0.35, shopW, groundY - h * 0.35, 6);
    ctx.fill();
    ctx.stroke();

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
      ctx.fillText('✨ 🪿 金鹅杂货总店 Lv.' + lv.neon_goose_sign + ' ✨', w / 2, h * 0.24 + 15);
    } else {
      ctx.fillStyle = '#8c4b20';
      roundRectPath(ctx, w * 0.3, h * 0.26, w * 0.4, 18, 5);
      ctx.fill();
      ctx.fillStyle = '#ffefd2';
      ctx.font = '800 10px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('翻翻童年杂货铺', w / 2, h * 0.26 + 13);
    }

    ctx.fillStyle = '#522c14';
    roundRectPath(ctx, shopX + 16, h * 0.46, shopW * 0.52, h * 0.28, 4);
    ctx.fill();

    if (lv.candy_counter > 0) {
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

    if (lv.popsicle_freezer > 0) {
      var fzX = w * 0.74;
      ctx.fillStyle = '#f1f7fc';
      ctx.strokeStyle = '#476582';
      ctx.lineWidth = 2;
      roundRectPath(ctx, fzX, h * 0.61, 56, groundY - h * 0.61 + 4, 5);
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#339af0';
      ctx.fillRect(fzX + 4, h * 0.68, 48, 8);
      ctx.fillStyle = '#fff';
      ctx.font = '800 8px "PingFang SC", sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('老冰棍 5毛', fzX + 28, h * 0.68 + 6.5);
    }

    if (lv.rocking_car > 0) {
      var carX = w * 0.13;
      var carY = groundY - 8;
      var rockAng = Math.sin(timeSec * 5) * 0.11;
      ctx.save();
      ctx.translate(carX, carY);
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
    ITEM_ASPECT: ITEM_ASPECT,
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
