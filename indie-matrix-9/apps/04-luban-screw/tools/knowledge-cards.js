/**
 * 榫卯打螺丝 - 离线古建知识卡片与章节命名库
 * 说明：仅由离线关卡工厂或人工审核后静态写入关卡包，不参与任何难度判定。
 */
'use strict';

var KNOWLEDGE_CARDS = [
  { id: 0, title: '燕尾榫', era: '新石器·河姆渡一脉', category: '经典榫卯', summary: '梯形榫头外大内小，越拉越紧，是木构抗拉防脱的灵魂结构。' },
  { id: 1, title: '斗拱', era: '西周至明清', category: '屋檐承重', summary: '层层叠置的斗与拱将屋顶荷载逐级分散到立柱，兼有减震柔度。' },
  { id: 2, title: '青石须弥座', era: '南北朝至明清', category: '台基基础', summary: '束腰莲瓣石座既抬高木构防潮，又以厚重基座稳住全殿重心。' },
  { id: 3, title: '歇山顶', era: '汉唐盛行', category: '屋顶形制', summary: '结合悬山与庑殿之长，正脊微翘、搏风垂鱼，兼具威严与轻盈。' },
  { id: 4, title: '应县木塔', era: '辽·清宁二年', category: '木构奇观', summary: '全塔不用一颗铁钉，仅靠五十余种斗拱咬合矗立近千年。' },
  { id: 5, title: '穿斗式构架', era: '南方民居', category: '结构体系', summary: '以多根细密落地柱串联穿枋，抗风抗震、通透灵巧。' },
  { id: 6, title: '抬梁式构架', era: '北方宫殿', category: '结构体系', summary: '柱上架梁、梁上立瓜柱，层层叠落，撑起阔大无柱的殿堂空间。' },
  { id: 7, title: '楔钉榫', era: '明式大木与家具', category: '接长榫卯', summary: '两段弯曲弧材对插后打入方楔，上下左右四向锁死不松。' },
  { id: 8, title: '粽角榫', era: '宋明家具', category: '三向交汇', summary: '三根方材在转角处三面斜格咬合，外如粽角浑然一体。' },
  { id: 9, title: '格肩榫', era: '传统门窗', category: '框格连接', summary: '榫肩裁出斜坡贴合，既遮蔽榫缝又大幅提升角部抗扭刚度。' },
  { id: 10, title: '走马销', era: '可拆装木构', category: '机关暗榫', summary: '一端粗一端细的暗销滑入槽道即锁紧，反向推滑方能拆解。' },
  { id: 11, title: '藻井', era: '汉唐以降', category: '天花顶棚', summary: '交木为井、层层内收成穹窿，寓意压火蓄水且兼具声学共鸣。' },
  { id: 12, title: '飞檐翘角', era: '唐宋成熟', category: '檐口工艺', summary: '檐角由老角梁与仔角梁挑出并反翘，兼顾采光、排水与飞动之美。' },
  { id: 13, title: '雀替', era: '北魏至清', category: '梁柱腋撑', summary: '置于梁枋与立柱交角处的雕花短枋，缩短梁跨并防剪力劈裂。' },
  { id: 14, title: '金丝楠木', era: '皇家御用良材', category: '建筑木料', summary: '木质细密芳香、防腐耐蛀，光线照射下可见如金丝般的结晶纹理。' },
  { id: 15, title: '霸王拳', era: '宋清殿阁', category: '角梁挑头', summary: '转角处大梁探出柱外雕作拳状，平衡内外屋面悬挑力矩。' },
  { id: 16, title: '柱础与覆盆', era: '商周至明清', category: '防潮节点', summary: '石质柱础隔断地气渗水，木柱仅平置其上，地震时可微滑消能。' },
  { id: 17, title: '独乐寺观音阁', era: '辽·统和二年', category: '木构奇观', summary: '历经二十余次强震依然安然，秘诀在于上千组半刚性榫卯节点。' },
  { id: 18, title: '十字咬合榫', era: '窗棂与构架', category: '平面交叉', summary: '两根横竖构件各剔半槽互嵌，实现齐平交叉且互为约束。' },
  { id: 19, title: '插肩榫', era: '传统桌案', category: '稳固节点', summary: '腿足开开口槽咬住牙板斜肩，越往下压越向内锁紧。' },
  { id: 20, title: '抱肩榫', era: '高足器物', category: '转角连接', summary: '束腰下方隐蔽的直角拉结榫，外观齐整无外露端头。' },
  { id: 21, title: '明榫与闷榫', era: '传统木作', category: '节点分类', summary: '穿透构件可见榫头的为明榫，隐于卯眼不外露的为闷榫。' },
  { id: 22, title: '银锭榫', era: '拼板加固', category: '防裂拉结', summary: '双燕尾对扣形似元宝，横嵌于两块拼板之间防止干缩开裂。' },
  { id: 23, title: '抄手榫', era: '宋《营造法式》', category: '交角锁扣', summary: '两片方木斜削互搭如拱手相抱，兼具方向定位与抗剪能力。' },
  { id: 24, title: '螳螂头榫', era: '传统栏杆', category: '勾挂节点', summary: '榫头末端带钩状凸起，落入卯口后向下扣紧防拔出。' },
  { id: 25, title: '侧脚与生起', era: '《营造法式》', category: '光学力学', summary: '外檐柱微向内倾称侧脚，角柱略高于中柱称生起，令殿宇稳如磐石。' },
  { id: 26, title: '平棊与井口天花', era: '宋清殿宇', category: '顶棚构造', summary: '木格方框镶嵌彩绘天花板，既遮蔽粗梁又保温防尘。' },
  { id: 27, title: '螭吻正脊', era: '汉唐演变', category: '屋脊镇物', summary: '压住正脊两端大木接头防止雨水渗入，兼作建筑轮廓收头。' },
  { id: 28, title: '木构生榫留缝', era: '木作经验', category: '热胀冷缩', summary: '顺纹干缩极小而横纹胀缩明显，老匠人为每处卯口预留呼吸余量。' },
  { id: 29, title: '旋子彩画', era: '元明清', category: '梁枋保护', summary: '以矿物颜料在额枋绘卷草旋纹，兼有防晒防虫裂的漆膜作用。' },
  { id: 30, title: '一斗三升', era: '唐宋小斗拱', category: '简洁承托', summary: '下方一只大坐斗承托上方三枚小升，常见于亭台檐廊下。' },
  { id: 31, title: '昂嘴挑檐', era: '重檐殿阁', category: '杠杆减力', summary: '斜穿斗拱的翘昂如杠杆，用内侧屋架重量压住外挑飞檐。' },
  { id: 32, title: '瓜柱与驼峰', era: '抬梁节点', category: '传力垫块', summary: '短小瓜柱下垫驼峰座，将上层脊槫重量平稳传入下层大梁。' },
  { id: 33, title: '琉璃筒瓦', era: '北魏至清', category: '屋面防水', summary: '底铺板瓦仰瓦，缝隙倒扣筒瓦，雨雪顺瓦垄急泄不积水。' },
  { id: 34, title: '冰裂纹窗格', era: '江南园林', category: '棂花拼榫', summary: '数十根短木以斜角攒接出碎冰肌理，看似随意实则受力闭环。' },
  { id: 35, title: '双夹榫', era: '大木作', category: '高强连接', summary: '以双片厚榫夹住立材两侧肩部，抗弯能力较单榫翻倍。' },
  { id: 36, title: '鲁班尺', era: '春秋传承', category: '营造度量', summary: '全尺八寸对应吉凶刻度，背后凝聚着古代木作模数化与人体工学。' },
  { id: 37, title: '天工开物·榫卯', era: '明·宋应星', category: '典籍记载', summary: '传统木工在无胶水环境下，依靠木纹方向与斜面摩擦力实现百年稳固。' },
  { id: 38, title: '牌坊冲天柱', era: '明清石木', category: '纪念构筑', summary: '高耸立柱穿出横坊顶天立地，全靠夹杆石与暗榫稳固抗风。' },
  { id: 39, title: '泮池半月桥', era: '文庙园林', category: '水景庭院', summary: '水池蓄水调节木构微环境湿度，并倒映殿阁飞檐构成虚实相生。' }
];

var CHAPTER_TITLES = [
  '初窥榫卯', '巧解连环', '鲁班学徒', '层叠玄机', '千钧一钉',
  '阴阳咬合', '九宫锁心', '玲珑拆解', '天工开物', '营造法式',
  '斗拱重檐', '燕尾藏锋', '飞檐流云', '金柱擎天', '藻井生辉',
  '紫檀秘局', '楠木匠心', '玄机千重', '宗师试炼', '万象归宗'
];

var LEVEL_MOTIFS = [
  '燕尾初锁', '双木交错', '重昂叠压', '穿斗巧构', '格肩破局',
  '走马暗销', '四向咬合', '悬梁微倾', '藻井回环', '银锭连枝',
  '雀替承力', '飞檐借势', '抄手相扣', '瓜柱定心', '冰裂迷阵',
  '双夹玄门', '侧脚稳势', '棱花穿云', '角梁破封', '榫卯归一'
];

function buildLevelTitle(levelNum, tier) {
  var chapterIdx = Math.min(CHAPTER_TITLES.length - 1, Math.floor((levelNum - 1) / 26));
  var motif = LEVEL_MOTIFS[(levelNum * 7 + chapterIdx * 3) % LEVEL_MOTIFS.length];
  var base = CHAPTER_TITLES[chapterIdx] + ' · ' + motif;
  if (tier === 'super_hard') return base + '【超难】';
  if (tier === 'hard') return base + '【困难】';
  if (tier === 'relief') return base + '【解压】';
  return base;
}

module.exports = {
  KNOWLEDGE_CARDS: KNOWLEDGE_CARDS,
  CHAPTER_TITLES: CHAPTER_TITLES,
  LEVEL_MOTIFS: LEVEL_MOTIFS,
  buildLevelTitle: buildLevelTitle
};
