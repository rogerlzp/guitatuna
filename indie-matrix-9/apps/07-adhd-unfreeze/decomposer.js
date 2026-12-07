/**
 * 脑雾破冰 Unfreeze - 本地零延迟语义拆解引擎 & 社恐语气判官 (decomposer.js)
 * 100% 离线可用 + 可选挂载自定义 OpenAI 兼容大模型接口
 */
(function (global) {
  'use strict';

  // 6 个经典 r/ADHD 执行功能瘫痪场景一键填入示例
  var BRAIN_DUMP_PRESETS = [
    {
      id: 'combo_classic',
      emoji: '📦',
      label: '周末搬家+回老板邮件+拿快递',
      text: '救命这周末要搬家打包，还要给老板回那封尴尬的延期邮件，顺便下午五点半必须出门拿快递！'
    },
    {
      id: 'messy_room',
      emoji: '🧺',
      label: '整理乱成猪窝的房间',
      text: '救命房间乱成猪窝了衣服堆满半张床，桌上还有三个外卖盒没扔，下午四点朋友还要来家里坐坐！'
    },
    {
      id: 'reimburse_hell',
      emoji: '🧾',
      label: '拖延半个月的报销单',
      text: '拖延半个月的差旅报销单还没填，还要在邮箱里翻三张电子发票打印贴好，今天下班前财务截止！'
    },
    {
      id: 'social_dread',
      emoji: '💬',
      label: '高难度回消息社交恐惧',
      text: '微信躺着老板追问方案的消息一直不敢点开回，还要婉拒前同事周末聚餐邀请，越拖心里越慌！'
    },
    {
      id: 'exam_blank',
      emoji: '📚',
      label: '考前复习大脑空白',
      text: '明天上午九点就要专业课考试了，看着厚厚一摞PPT大脑一片空白，手机刷了俩小时根本停不下来！'
    },
    {
      id: 'bed_glue',
      emoji: '🚿',
      label: '洗漱出门胶水瘫痪',
      text: '明明约了十一点半出门办事，现在还瘫在被窝里没洗头没换衣服，身体像被强力胶粘在床上了！'
    }
  ];

  // 社恐语气判官 5 个经典高敏触发示例
  var TONE_PRESETS = [
    {
      label: '死亡句号：「好的。」',
      relation: 'boss',
      text: '好的。'
    },
    {
      label: '模糊施压：「这事你看着办吧，尽快。」',
      relation: 'boss',
      text: '这事你看着办吧，尽快。'
    },
    {
      label: '突然约谈：「方案看过了，下午3点来聊下」',
      relation: 'boss',
      text: '你昨天发的方案我看过了，下午3点来会议室聊一下。'
    },
    {
      label: '催命追问：「怎么现在才回？客户在问了」',
      relation: 'colleague',
      text: '怎么现在才回消息？客户那边已经在催进度了。'
    },
    {
      label: '疑似冷淡：「行吧，那就先这样，辛苦」',
      relation: 'client',
      text: '行吧，那就先这样，辛苦。'
    }
  ];

  // 检测焦虑强度以自动推荐默认辣椒等级 (1~5)
  function detectRecommendedSpice(fullText) {
    var heavyMarkers = /救命|崩溃|猪窝|空白|不敢|停不下来|胶|瘫|完蛋|死定了|焦虑|慌|烦死|拖延半个月|一团糟/;
    var mediumMarkers = /尴尬|麻烦|好多|必须|来不及|催|不想动|头大/;
    if (heavyMarkers.test(fullText)) return 5;
    if (mediumMarkers.test(fullText)) return 4;
    return 3;
  }

  // 提取时间词与紧急度
  function extractTimeAndUrgency(clause) {
    var timeRegexes = [
      /(?:今天|今晚|明天|明早|后天|大后天)?(?:上午|下午|晚上|中午|凌晨|早上)?[一二三四五六七八九十\d]{1,2}(?:点|:)[半\d零一二三四五六七八九十]*(?:分)?(?:前|之前)?/,
      /(?:半小时|十来分钟|\d+\s*(?:分钟|小时))(?:内|后|之内|以前)?/,
      /今天(?:下班前|之内|晚上|下午|中午)?/,
      /今晚(?:睡前|十二点前)?/,
      /明天(?:上午|早上|下午|晚上|一早)?/,
      /这周末|本周末|周末前|周末/,
      /本周[一二三四五六日天末]?|周[一二三四五六日天](?:前)?/,
      /月底前|月底|下班前|中午前|出门前/
    ];

    var matchedTime = '';
    for (var i = 0; i < timeRegexes.length; i++) {
      var m = clause.match(timeRegexes[i]);
      if (m && m[0]) {
        matchedTime = m[0];
        break;
      }
    }

    var isCritical = /必须|马上|立刻|截止|来不及|迟到|今天下班|下午[一二三四五六七八九十\d]+点|上午[一二三四五六七八九十\d]+点|十一点|五点半|四点|九点|\d+分钟|半小时/.test(clause);
    var isHigh = /老板|客户|明天|今晚|今天|尽快|催|考试|面试/.test(clause);
    var isMedium = /周末|本周|周[一二三四五六日天]|后天|朋友.*来/.test(clause);

    var urgency = 'normal';
    var urgencyLabel = '🌱 随时破冰';
    if (isCritical) {
      urgency = 'critical';
      urgencyLabel = '🔥 紧迫死线';
    } else if (isHigh) {
      urgency = 'high';
      urgencyLabel = '⚡ 优先处理';
    } else if (isMedium) {
      urgency = 'medium';
      urgencyLabel = '📅 近期节点';
    }

    return {
      timeBadge: matchedTime || (isCritical ? '今日必达' : ''),
      urgency: urgency,
      urgencyLabel: urgencyLabel
    };
  }

  // 判断子句是否只是纯情绪吐槽或纯背景截止说明（没有独立可执行动作，应合并到前一个任务）
  function isPureContextOrEmotionClause(clause) {
    var cleaned = clause.replace(/[！!。？?～~\s]/g, '');
    if (!cleaned || cleaned.length <= 2) return true;

    // 典型的纯情绪/状态/背景子句
    var pureEmotionPatterns = [
      /^越拖越/,
      /^越想越/,
      /^心里(?:好|越|太)?慌/,
      /^完全不知道从哪/,
      /^根本停不下来/,
      /^手机刷了.*停不下来/,
      /^身体像被.*粘/,
      /^大脑一片空白$/,
      /^人已经麻了/,
      /^好崩溃/,
      /^真的不想动/,
      /^怕对方觉得/,
      /^(?:今天|明天|下午|晚上|月底).*财务截止$/,
      /^财务.*截止$/,
      /^(?:下午|晚上|明天|周末).*朋友还要来/,
      /^朋友还要来家里/
    ];
    for (var i = 0; i < pureEmotionPatterns.length; i++) {
      if (pureEmotionPatterns[i].test(cleaned)) return true;
    }
    return false;
  }

  // 清洗子句开头的口语连接词和感叹词，提炼干净的任务标题
  function cleanTaskTitle(clause) {
    var t = clause.trim();
    t = t.replace(/^(?:救命啊?|天哪|完蛋了?|啊啊啊+|呜呜+|崩溃了?|妈呀|烦死了?)[，,、\s]*/g, '');
    t = t.replace(/^(?:还要|顺便|另外|还有|接着|然后|同时|并且|以及|还得|再去|再把|我还得|我还要|今天还要|明明)[，,、\s]*/g, '');
    t = t.replace(/[！!。；;～~]+$/g, '').trim();

    // 针对常见瘫痪表达做温和行动化润色
    if (/看着.*PPT.*大脑一片空白/.test(t) || /专业课考试.*PPT/.test(t)) {
      return '突击过一遍考试复习 PPT';
    }
    if (/瘫在被窝里.*没洗头没换衣服/.test(t)) {
      return '脱困起床洗漱、洗头换衣准备出门';
    }
    if (/约了.*出门/.test(t) && t.length < 18) {
      return t;
    }
    // 去掉尾部纯状态补充
    t = t.replace(/[，,]\s*(?:越拖.*|完全不知道.*|身体像.*|手机刷了.*)$/, '');
    if (t.length > 34) {
      t = t.slice(0, 33) + '…';
    }
    return t || '清理眼前的一件小事';
  }

  // 识别任务原型分类
  function detectCategory(text) {
    if (/搬家|打包|装箱|行李|收纳箱/.test(text)) return 'packing';
    if (/被窝|洗头|洗澡|洗漱|刷牙|起床|胶.*床|没换衣服/.test(text)) return 'hygiene_leave';
    if (/外卖盒|垃圾|倒垃圾|扔掉|清理桌/.test(text) && !/衣服堆/.test(text)) return 'trash_desk';
    if (/房间|猪窝|整理|收拾|打扫|乱|床铺|床单|床上的|地上的|衣服堆|脏衣|铲屎|洗碗/.test(text)) return 'cleaning';
    if (/报销|发票|财务|账单|税|填表|申请单|合同|盖章/.test(text)) return 'reimbursement';
    if (/邮件|微信|回消息|回复|老板|婉拒|拒绝|道歉|催进度|客户|沟通|群里/.test(text)) return 'email_reply';
    if (/拿快递|取快递|取件|驿站|丰巢|寄快递|买菜|超市|拿外卖|跑腿/.test(text)) return 'errand_delivery';
    if (/考试|复习|PPT|论文|作业|背书|刷题|网课|看书|备考/.test(text)) return 'exam_study';
    if (/出门见|出门办/.test(text)) return 'hygiene_leave';
    if (/周报|月报|总结|写方案|代码|改bug|汇报|简历|文档/.test(text)) return 'work_report';
    if (/洗衣服|洗衣机|晾衣服|叠衣服/.test(text)) return 'laundry';
    if (/预约|挂号|牙医|医院|打电话|客服|抢票|订票/.test(text)) return 'appointment';
    return 'generic';
  }

  var CATEGORY_META = {
    packing: { icon: '📦', tag: '空间打包' },
    trash_desk: { icon: '🗑️', tag: '桌面减负' },
    cleaning: { icon: '🧺', tag: '房间抢救' },
    reimbursement: { icon: '🧾', tag: '行政报销' },
    email_reply: { icon: '💬', tag: '破冰沟通' },
    errand_delivery: { icon: '🏃', tag: '出门取件' },
    exam_study: { icon: '📚', tag: '无痛复习' },
    hygiene_leave: { icon: '🚿', tag: '起床启动' },
    work_report: { icon: '💻', tag: '文档产出' },
    laundry: { icon: '👕', tag: '衣物洗护' },
    appointment: { icon: '📞', tag: '事务预约' },
    generic: { icon: '✨', tag: '微步行动' }
  };

  // 核心：根据分类、原始语境和辣椒等级 (1~5) 生成微步骤列表
  // 5 级辣椒的第 1 步永远是「🧊 零阻力 30 秒破冰动作」！
  function buildStepsForSpice(category, title, rawClause, spiceLevel) {
    var level = Math.max(1, Math.min(5, parseInt(spiceLevel, 10) || 3));
    var templates = getCategoryStepTemplates(category, title, rawClause);
    var rawList = templates[level] || templates[3];

    return rawList.map(function (item, idx) {
      return {
        id: 'st_' + idx + '_' + Math.random().toString(36).slice(2, 6),
        text: item.text,
        estMinutes: item.est,
        isIcebreaker: !!item.ice,
        done: false
      };
    });
  }

  function getCategoryStepTemplates(category, title, raw) {
    var whoMatch = raw.match(/老板|导师|客户|前同事|同事|财务|室友|房东|HR/);
    var targetPerson = whoMatch ? whoMatch[0] : '对方';

    var map = {
      packing: {
        1: [
          { text: '准备空纸箱/大袋子并清空一处打包台面', est: 5 },
          { text: '按「当季必用」与「非急用」快速装满 2 个箱子', est: 15 },
          { text: '封口用马克笔写上房间区域，靠墙叠放', est: 5 }
        ],
        2: [
          { text: '找出 2 个空纸箱或大号编织袋放在房间中央', est: 2 },
          { text: '先把书桌/柜子表面最显眼的杂物扫进第一个箱子', est: 8 },
          { text: '把不穿的换季衣物卷起来塞进第二个袋子', est: 10 },
          { text: '胶带封口贴上便签，把门口通道留出来', est: 4 }
        ],
        3: [
          { text: '拿 1 个空纸箱或大塑料袋放在脚边，不急着分类', est: 1 },
          { text: '设 5 分钟倒计时：只装「最近一周绝对用不到」的书或摆件', est: 5 },
          { text: '把床上/椅背上的非当季衣服直接抱进大袋子里', est: 5 },
          { text: '拿一个专门的小袋子装充电器、证件、钥匙等随身急救包', est: 3 },
          { text: '给装满的箱袋封口写上大字标签，推到墙角摞好', est: 3 }
        ],
        4: [
          { text: '先别想全屋有多少东西！只找 1 个空箱或大垃圾袋摊开在地上', est: 1, ice: true },
          { text: '顺手把视线内最容易拿的 5 本书或杂物放进箱底', est: 2 },
          { text: '准备一个「搬家首日生存袋」：扔进充电器、洗漱品和明天换洗衣物', est: 3 },
          { text: '把衣柜同一格里的衣服连衣架一起塞进大袋子（不用叠！）', est: 5 },
          { text: '清理桌面零碎小物，统一扫进一个小收纳盒里', est: 4 },
          { text: '用胶带封好刚刚装满的那一箱，用笔随便画个记号奖励自己', est: 2 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先别想整个房间！仅仅拿 1 个空纸箱或塑料袋放在脚边就好', est: 0.5, ice: true },
          { text: '站在原地不动，把触手可及的 3 件「这周用不着」的东西放进袋里', est: 1 },
          { text: '拿一个小包当「保命随身袋」，先把身份证/钥匙/手机充电线放进去', est: 2 },
          { text: '只盯住桌面左半边：把非必需品一股脑扫进纸箱，不用追求整齐', est: 3 },
          { text: '抓起衣柜里最厚重的 5 件衣服塞进箱子填缝，塞满即止', est: 3 },
          { text: '撕一条胶带把这第 1 个战利品箱封上，用笔写上「已搞定 #1」', est: 2 },
          { text: '喝两口水喘口气！今天能封好第一箱就已经打败 80% 的瘫痪了', est: 1 }
        ]
      },

      trash_desk: {
        1: [
          { text: '拿一个大垃圾袋把桌面外卖盒和废纸全部扫进去', est: 3 },
          { text: '把杯子碗筷集中拿到水槽泡上水', est: 2 },
          { text: '用湿巾擦一下空出来的桌面并把垃圾袋提到门口', est: 2 }
        ],
        2: [
          { text: '扯开 1 个新垃圾袋挂在桌边顺手位置', est: 1 },
          { text: '把桌上的外卖盒、饮料瓶和包装袋统统丢进去', est: 3 },
          { text: '抽两张湿巾把桌面油渍擦干净', est: 2 },
          { text: '系紧垃圾袋口，直接放到大门内侧准备带下楼', est: 1 }
        ],
        3: [
          { text: '抽 1 个空塑料袋套在手上或放在桌角', est: 1 },
          { text: '只捡外卖盒与空瓶子：像抓娃娃一样扔进垃圾袋', est: 2 },
          { text: '把桌上的餐巾纸团、吸管套、快递塑料皮扫进袋子', est: 2 },
          { text: '拿一张湿纸巾花 30 秒擦出电脑前那块干净区域', est: 1 },
          { text: '把垃圾袋打结拎到大门口地板上', est: 1 }
        ],
        4: [
          { text: '先不用擦桌子！只扯 1 个垃圾袋放在手边', est: 1, ice: true },
          { text: '把最占地方的那 1 个外卖盒盖上盖子塞进袋里', est: 1 },
          { text: '把剩余的外卖盒、空奶茶杯全部投篮进垃圾袋', est: 2 },
          { text: '把桌面需要留下的有用物品往左边推成一小堆', est: 2 },
          { text: '抽一张湿巾把腾出来的半张桌面擦清爽', est: 1 },
          { text: '系上垃圾袋口，拎到玄关门口放好', est: 1 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】别管桌子有多乱！仅仅抽出 1 个塑料袋张开放在桌边', est: 0.5, ice: true },
          { text: '只拿离你最近的那 1 个外卖盒或空瓶子，丢进袋子里', est: 1 },
          { text: '趁顺手把另外几个外卖盒/废纸团也扫进同一个袋子（不用分类！）', est: 2 },
          { text: '把袋口打个死结，彻底隔绝视觉脏乱和气味', est: 1 },
          { text: '抽 1 张湿巾（或沾水纸巾），只擦键盘前面巴掌大的一块地方', est: 1 },
          { text: '把绑好的垃圾袋踢/拎到入户门旁边，等出门顺手扔', est: 1 },
          { text: '深呼吸看一眼清爽的桌面中央，给自己点个赞！', est: 0.5 }
        ]
      },

      cleaning: {
        1: [
          { text: '把散落各处的脏衣服统一抱进脏衣篓/洗衣机', est: 5 },
          { text: '拿垃圾袋走一圈收走所有明显垃圾与空盒', est: 5 },
          { text: '把床铺被子一拉盖平，视觉瞬间整洁 70%', est: 3 }
        ],
        2: [
          { text: '把脏衣篓（或一个大盆）拖到床边正中间', est: 1 },
          { text: '先把床上的衣服分成「要洗扔篓里」和「还能穿搭椅背」两堆', est: 5 },
          { text: '拎个垃圾袋把桌上和地面的废纸盒瓶子一网打尽', est: 4 },
          { text: '把空出来的床单抚平、被子抖开铺好', est: 3 }
        ],
        3: [
          { text: '先不管地面！把脏衣篓拿到床边伸手可及的地方', est: 1 },
          { text: '只处理床面：把脏衣服扔进篓，干净衣服先抱到同一把椅子上', est: 4 },
          { text: '抖开被子铺平床面（制造一块干净的「视觉安全岛」！）', est: 2 },
          { text: '拿一个塑料袋绕房间半圈，只捡垃圾和外卖盒', est: 3 },
          { text: '把桌面上散乱的东西拢成整齐的一小摞推到角落', est: 3 }
        ],
        4: [
          { text: '先别看整个房间！只把脏衣篓踢到床边', est: 1, ice: true },
          { text: '从床上抓起 3 件肯定要洗的衣服投进脏衣篓', est: 2 },
          { text: '把床上剩下「穿过一次还能穿」的衣服抱到固定一把椅子上（不用叠！）', est: 3 },
          { text: '把空出来的被子一抖一铺，立刻收获一张清爽的床', est: 2 },
          { text: '拎一个小袋子把表面显眼的纸团、空瓶快速捡走', est: 3 },
          { text: '把门口地板上的鞋子用脚拨正排齐', est: 1 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先别管地面和桌子！仅仅把床上的 1 件脏衣服扔进脏衣篓', est: 0.5, ice: true },
          { text: '顺手再抓床上最显眼的 3 件脏衣服投篮进脏衣篓', est: 1 },
          { text: '把床上剩余干净衣服直接拢成一抱，暂时转移到椅子上（绝不叠衣服！）', est: 2 },
          { text: '用 30 秒把被子拉平盖住床面——恭喜拥有全屋第一块干净绿洲！', est: 1 },
          { text: '拿 1 个塑料袋，只捡视线里最碍眼的 5 个垃圾/空盒', est: 2 },
          { text: '把桌上的杂物往边角推整齐，腾出中间一块空地', est: 2 },
          { text: '停下来环顾一下！房间已经从猪窝恢复人类宜居状态啦', est: 0.5 }
        ]
      },

      reimbursement: {
        1: [
          { text: '打开邮箱/微信卡包把所有电子发票 PDF 下载到同一个文件夹', est: 6 },
          { text: '打开报销系统填好日期、事由与合计金额', est: 8 },
          { text: '上传或打印贴好发票附件，点击提交给财务', est: 5 }
        ],
        2: [
          { text: '在桌面新建一个名为「今日报销」的空文件夹', est: 1 },
          { text: '去邮箱和打车/外卖软件把对应发票 PDF 统统存进该文件夹', est: 6 },
          { text: '登录报销单页面，对照文件夹里的发票逐条填入金额', est: 6 },
          { text: '上传附件（或打印出来拿胶水一贴）直接提交', est: 4 }
        ],
        3: [
          { text: '在电脑桌面新建一个「报销发票」文件夹，并打开邮箱页面', est: 1 },
          { text: '在邮箱搜索框搜关键词「发票」，把那几封附件 PDF 下载进文件夹', est: 4 },
          { text: '顺手检查微信/打车小程序有没有漏掉的行程单，一并导出', est: 3 },
          { text: '打开公司报销系统新建单据，照着文件名把金额填进去', est: 5 },
          { text: '拖入 PDF 附件（如需纸质则一键连打并用固体胶贴上），点提交！', est: 4 }
        ],
        4: [
          { text: '先别算总账！只在桌面右键新建一个「发票」空文件夹', est: 1, ice: true },
          { text: '打开邮箱搜「发票」二字，先把看到的第 1 张 PDF 下载进去', est: 2 },
          { text: '把剩下的几张电子发票也拖进同一个文件夹，看一眼共有几张', est: 3 },
          { text: '打开财务报销网页，先只填好姓名、部门和出差/项目标题', est: 2 },
          { text: '一张张打开刚才的 PDF，把上面的小写数字抄进报销行里', est: 4 },
          { text: '批量上传或打印贴好单据，点击「提交审批」彻底解脱！', est: 3 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先别算钱也别找全！仅仅在桌面新建一个叫「报销」的空文件夹', est: 0.5, ice: true },
          { text: '打开邮箱在搜索框输入「发票」两个字按回车，只管搜出来看一眼', est: 1 },
          { text: '点开第一封发票邮件，把附件 PDF 下载进刚刚的「报销」文件夹', est: 2 },
          { text: '如法炮制把另外几张发票也存进该文件夹（齐了就停，不纠结小额漏单）', est: 3 },
          { text: '点开报销系统新建空白单，先把不用动脑的「报销事由」打上去', est: 2 },
          { text: '对照文件夹里的 PDF 填入金额并挂载附件/打印粘贴', est: 4 },
          { text: '深吸一口气按下「提交」按钮——拖了半个月的巨石瞬间粉碎！', est: 1 }
        ]
      },

      email_reply: {
        1: [
          { text: '点开对话看清对方核心诉求（不带情绪只看事实）', est: 2 },
          { text: '用「结论/现状 + 下一步时间点」写 2~3 句简短草稿', est: 3 },
          { text: '读一遍删掉多余道歉词，直接点击发送并扣下手机', est: 1 }
        ],
        2: [
          { text: '深呼吸一口，点开消息只提取「对方到底在问哪件事」', est: 1 },
          { text: '在备忘录（或本App语气判官页）先写两句草稿，避免手滑秒发焦虑', est: 3 },
          { text: '给出明确时间预期或礼貌边界，粘贴进聊天框/邮件框', est: 2 },
          { text: '倒数 3-2-1 按下发送键，立刻切走屏幕奖励自己', est: 1 }
        ],
        3: [
          { text: '告诉自己「晚回总比不回强」，点开那条消息快速扫一眼重点', est: 1 },
          { text: '不用解释长篇心路历程！只写第1句：确认收到 / 简短致歉晚回', est: 2 },
          { text: '写第2句核心干货：目前的实际进度，或明确婉拒的客观原因', est: 2 },
          { text: '写第3句收尾：给出确定的下一步节点（如「周四中午前发您新版」）', est: 2 },
          { text: '复制进输入框直接点发送，把手机反扣在桌面上松一口气！', est: 1 }
        ],
        4: [
          { text: '先别逼自己立刻发出去！只打开备忘录打上称呼（如「' + targetPerson + '您好，」）', est: 1, ice: true },
          { text: '去瞄一眼原消息的最后一句，确认对方需要的是「进度」还是「表态」', est: 1 },
          { text: '在备忘录接上一句大实话：说明当前卡点或礼貌说明时间冲突', est: 2 },
          { text: '补上一句让人安心的确定性方案（具体几点给结果 / 下次再约）', est: 2 },
          { text: '通读一遍，把卑微讨好的多余废话删掉，保持不卑不亢', est: 1 },
          { text: '粘贴到对话框按下发送！发完立刻关掉窗口不盯屏幕等回复', est: 1 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】绝不逼你现在点发送！只打开空白备忘录打上「' + targetPerson + '好，」三个字', est: 0.5, ice: true },
          { text: '把眼睛眯起来点开未读消息看 5 秒钟：只找问号前面的那几个核心词', est: 1 },
          { text: '切回备忘录套公式写第一句：「刚处理完手头急事看到消息，让您久等了」', est: 1.5 },
          { text: '写第二句客观结论（延期就给新死线；婉拒就说「周末已有既定安排去不了」）', est: 2 },
          { text: '卡壳的话直接点顶部「💬 语气判官」一键生成高情商回复复制过来', est: 1 },
          { text: '把写好的这三句话粘贴进聊天/邮件框，屏住呼吸点一下「发送」', est: 1 },
          { text: '发完立刻锁屏站起来伸个懒腰！天根本不会塌下来！', est: 0.5 }
        ]
      },

      errand_delivery: {
        1: [
          { text: '打开取件短信/小程序截图保存取件码', est: 1 },
          { text: '穿鞋拿钥匙手机出门直奔驿站/快递柜', est: 10 },
          { text: '取回快递进门顺手拆掉外包装扔门口垃圾袋', est: 3 }
        ],
        2: [
          { text: '在手机上翻出取件码并截屏（省得在驿站门口现翻信号卡顿）', est: 1 },
          { text: '套上一件随便能出门的外套，摸一下钥匙和手机', est: 2 },
          { text: '穿鞋推门下楼，去把快递抱回来', est: 10 },
          { text: '进门趁热打铁拆开外箱，把快递盒直接留在门口待扔区', est: 2 }
        ],
        3: [
          { text: '先在手机搜「快递/驿站」把所有待取件码截屏置顶', est: 1 },
          { text: '抓起椅背上一件宽松外套套上（戴个帽子/口罩免洗头零社交压力！）', est: 2 },
          { text: '穿好运动鞋，确认口袋里有手机和钥匙/门禁卡', est: 1 },
          { text: '推门走出去取件（顺手可以把门口那袋垃圾捎下楼扔掉！）', est: 10 },
          { text: '回家在玄关直接拆包取出物品，不让脏纸箱进卧室', est: 2 }
        ],
        4: [
          { text: '先不用换衣服！只解锁手机把取件码截一张图', est: 1, ice: true },
          { text: '找一顶帽子或口罩戴上，套上最顺手的外套（零形象包袱出门法）', est: 1.5 },
          { text: '走到玄关把双脚塞进鞋子里，手握门把手', est: 1 },
          { text: '默念口诀「手机、钥匙」摸一下口袋，拉开门走出去', est: 1 },
          { text: '快步去驿站对照截屏报码拿件', est: 8 },
          { text: '凯旋回家！喝口水庆祝完成今日外出任务', est: 2 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先别管换不换衣服！只解锁手机搜「取件码」截屏保存', est: 0.5, ice: true },
          { text: '从床上/椅子上先把两条腿挪到地板上站起来', est: 0.5 },
          { text: '套上一件深色外套+戴上口罩或帽子（没人会看你，安全感拉满！）', est: 1.5 },
          { text: '走到门口把脚伸进不用系鞋带的鞋子里，揣上手机钥匙', est: 1 },
          { text: '拧开门把手迈出家门第一步——最难的启动关已经过了！', est: 1 },
          { text: '照着手机相册里的截屏拿完快递往回走', est: 8 },
          { text: '进门换回拖鞋！你成功在死线前搞定了出门任务！', est: 1 }
        ]
      },

      exam_study: {
        1: [
          { text: '把手机扔到够不着的床上，打开第 1 份复习 PPT/提纲', est: 2 },
          { text: '快速浏览目录与加粗红字考点，标记出常考题型', est: 15 },
          { text: '合上屏幕在白纸上默写/复述刚才记住的 3 个核心概念', est: 5 }
        ],
        2: [
          { text: '把手机调成静音反扣到三米外，电脑只留课件窗口', est: 1 },
          { text: '先花 3 分钟从头到尾翻一遍 PPT 页数和章节大标题（建立全局底数）', est: 3 },
          { text: '精读第一章标红/总结页，在纸上随手画关键词连线', est: 10 },
          { text: '看一道往年例题或课后题对一下答案套路', est: 6 }
        ],
        3: [
          { text: '物理隔离多巴胺劫持：把手机放到房间另一头充电', est: 1 },
          { text: '打开第一份 PPT，拿出一张空白草稿纸和一支顺手的笔', est: 1 },
          { text: '不求背诵！像看连环画一样只看前 15 页的大标题和红字结论', est: 5 },
          { text: '把刚才看到的 3 个最重要公式/名词抄在草稿纸最上方', est: 4 },
          { text: '闭眼复述一遍那 3 个词的含义，搞懂一点赚一分！', est: 3 }
        ],
        4: [
          { text: '先别想还有几百页没看！只把手机放到手够不到的地方', est: 1, ice: true },
          { text: '双击打开第 1 个课件文件，翻到目录页深呼吸一口', est: 1 },
          { text: '在桌边放一张废纸和笔，写下第 1 章的标题四个字', est: 1 },
          { text: '设定 5 分钟：只找课件里带颜色/加粗的重点句读出声来', est: 5 },
          { text: '遇到看不懂的推导直接跳过画个星号，绝不在同一页卡死超过 1 分钟', est: 4 },
          { text: '在纸上勾掉看过的这一小节，收获实实在在的保底分数', est: 2 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】别管明早考多少内容！先把手机轻轻放到够不着的床尾/柜子上', est: 0.5, ice: true },
          { text: '只点开第一份 PPT 的封面页，在面前摊开一张白纸拿好笔', est: 1 },
          { text: '告诉自己「看懂一页就多拿两分」，只翻前 5 页扫一眼大标题', est: 2 },
          { text: '挑第 1 个标红的核心概念，不背原文，用大白话在纸上写 5 个字解释它', est: 2 },
          { text: '再往后快速划拉 10 页，只抓「小结页/公式页」拍照进脑海', est: 4 },
          { text: '合上眼睛在脑子里回放刚刚纸上写的关键词，居然真的记住了！', est: 2 },
          { text: '站起来喝口水！大脑空白冰层已经破开，继续滚雪球吧！', est: 1 }
        ]
      },

      hygiene_leave: {
        1: [
          { text: '掀开被子一角坐起来，去卫生间放热水洗漱洗头', est: 12 },
          { text: '擦干吹干头发，换上今天出门要穿的衣服裤子', est: 8 },
          { text: '装好随身包穿鞋出门', est: 3 }
        ],
        2: [
          { text: '倒数 3-2-1 先把一只脚伸出被窝踩在拖鞋上坐起来', est: 1 },
          { text: '走进卫生间拧开热水龙头，刷牙洗脸（来不及洗头就只洗刘海/戴帽！）', est: 8 },
          { text: '快速吹干，套上最不用费脑搭配的一身舒适衣服', est: 5 },
          { text: '抓起包、手机和钥匙推门出发', est: 2 }
        ],
        3: [
          { text: '在被窝里动一动脚趾头，掀开被子一角让冷空气唤醒身体坐起来', est: 1 },
          { text: '穿上拖鞋直接晃进卫生间，先把热水开着听水声激活状态', est: 2 },
          { text: '快速洗头/只洗刘海救急 + 刷牙洗脸一条龙', est: 8 },
          { text: '吹干头发，换上最顺手的一套得体衣服（别在镜子前纠结换装！）', est: 5 },
          { text: '揣好手机钥匙充电宝，穿鞋拉门出发！', est: 2 }
        ],
        4: [
          { text: '先别想出门多累！只在被窝里伸个懒腰，把半边身子撑起来靠在床头', est: 1, ice: true },
          { text: '把两条腿甩出床沿踩进拖鞋，站起身走到卫生间门口', est: 1 },
          { text: '拧开温水冲一下手腕和脸（时间紧就只洗前额刘海或喷干发喷雾+帽子！）', est: 5 },
          { text: '挤好牙膏刷 1 分钟牙，整个人瞬间清醒一半', est: 2 },
          { text: '从衣柜抓起最百搭的一件上衣和裤子直接套上', est: 3 },
          { text: '拿上手机钥匙穿鞋出门，只要出了门你就赢麻了！', est: 2 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】还不用下床！先把手机举高深吸一口气，动动脚趾把一只脚伸出被窝', est: 0.5, ice: true },
          { text: '默数 3-2-1 掀开被子坐起来，双脚踩进床边的拖鞋里', est: 1 },
          { text: '像机器人一样不用思考，直接迈步走进卫生间打开温水龙头', est: 1 },
          { text: '救急策略：时间够就冲个快澡洗头；不够就只洗刘海吹干（完美伪装刚洗过！）', est: 6 },
          { text: '顺手刷个牙擦把脸，清爽感立刻驱散脑雾', est: 2 },
          { text: '抓起最舒服不用熨烫的一套衣服穿上，完全不纠结穿搭', est: 3 },
          { text: '揣上手机钥匙穿鞋推门——胶水封印彻底解除！', est: 1 }
        ]
      },

      work_report: {
        1: [
          { text: '新建空白文档写下 3 个一级大纲标题', est: 3 },
          { text: '翻看本周聊天记录/日程把做过的事填进子弹列表', est: 10 },
          { text: '通读顺一遍措辞，保存发送', est: 4 }
        ],
        2: [
          { text: '打开空白文档先把标题和日期打上去告别白屏恐惧', est: 1 },
          { text: '列出「已完成 / 进行中 / 下周计划」三个空框架', est: 2 },
          { text: '打开微信工作群/日历往回翻，每看到一件事就记一行口水话', est: 8 },
          { text: '把口水话稍微润色成正式短句，直接提交', est: 4 }
        ],
        3: [
          { text: '新建文档，先把上周的旧模板复制过来清空内容留壳子', est: 1 },
          { text: '不用管文采！先随便敲下这周印象最深的 2 件事当热身', est: 3 },
          { text: '翻一眼近三天聊天记录和已发邮件，漏掉的杂活也算产出补进去', est: 5 },
          { text: '给每条后面补一个百分比或结果数字（立刻显得超专业）', est: 3 },
          { text: '检查没有错别字就点击发送，完成比完美重要一万倍！', est: 2 }
        ],
        4: [
          { text: '先别想怎么写得漂亮！只新建一个文档打上标题回车', est: 1, ice: true },
          { text: '敲下「1. 2. 3.」三个数字序号占坑，消灭空白页压迫感', est: 1 },
          { text: '允许自己写「烂草稿」：用大白话把刚做完的一件事敲在第 1 行', est: 3 },
          { text: '翻看工作聊天记录再凑够另外 2~3 条事项', est: 4 },
          { text: '写两句下阶段要推进的动作收尾', est: 3 },
          { text: '保存导出或粘贴发出，合上电脑休息！', est: 2 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】绝不追求文笔！只打开文档敲下标题和「一、本周进展」六个字', est: 0.5, ice: true },
          { text: '启用「烂草稿豁免权」：用跟朋友说话的大白话随便打下第一条做过的事', est: 2 },
          { text: '点开工作微信/日历扫一眼周二周三干了啥，再凑 2 条简短记录', est: 3 },
          { text: '把口语词微调一下（比如「弄完了」改成「已完成闭环」）', est: 2 },
          { text: '在底下补两行下周准备推进的小目标', est: 2 },
          { text: '扫一眼没有明显笔误，果断按下保存/发送键', est: 1 },
          { text: '伸个大懒腰！又搞定一份让人头疼的产出！', est: 0.5 }
        ]
      },

      laundry: {
        1: [
          { text: '把脏衣服抱进洗衣机，倒入洗衣液按下启动', est: 3 },
          { text: '设个洗完提醒闹钟防止闷在桶里忘晒', est: 1 },
          { text: '洗好后拿衣架挂上阳台晾晒杆', est: 6 }
        ],
        3: [
          { text: '打开洗衣机舱门，把脏衣篓拖过来', est: 1 },
          { text: '掏一下口袋确认没纸巾耳机，把衣服塞进滚筒', est: 2 },
          { text: '倒一盖洗衣液/扔一颗凝珠，关门按「快洗/标准洗」启动', est: 1 },
          { text: '立刻在本 App 挂一个提醒链，防止洗完忘在里面发臭！', est: 1 },
          { text: '响铃后去拿衣架一件件抖平挂起来', est: 5 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先别想晾衣服的事！只走到洗衣机前把盖子/舱门拉开', est: 0.5, ice: true },
          { text: '抱起最上面那一团脏衣服塞进洗衣机里', est: 1 },
          { text: '顺手摸一下裤兜有没有纸巾，扔一颗洗衣凝珠（或倒半盖洗衣液）', est: 1 },
          { text: '关紧舱门按下电源和「开始」键，听水流声响起', est: 0.5 },
          { text: '在本卡片点「🔔 提醒链」设个倒计时，绝不让衣服闷在桶里过夜！', est: 1 },
          { text: '等洗好后，只管拿衣架挂起来通风就行，袜子小件直接夹上晾衣夹', est: 5 },
          { text: '闻闻干净清香的衣服，给超棒的自己点亮星星！', est: 0.5 }
        ]
      },

      appointment: {
        1: [
          { text: '打开对应公众号/App或电话号码页面，确认空余时段', est: 3 },
          { text: '选定一个不用早起的安全时间段提交预约', est: 2 },
          { text: '把预约成功的时间加进手机日历提醒', est: 1 }
        ],
        3: [
          { text: '解锁手机直接搜索目标公众号/小程序或预约电话', est: 1 },
          { text: '看一眼自己哪天下午最宽裕（ADHD 友好原则：尽量不约大清早！）', est: 2 },
          { text: '点选时段填入基本信息（如需打电话，先在纸上写好要问的那1句话）', est: 2 },
          { text: '点击确认预约/打完挂断', est: 2 },
          { text: '截图保存预约凭证，避免到时候找不到入口', est: 1 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】先不用点确认！只解锁手机在搜索框打出要预约的名字', est: 0.5, ice: true },
          { text: '点进预约页面浏览一下有哪些可选日期，完全没压力', est: 1 },
          { text: '挑一个偏下午、前后没别的事的宽松时段（给足出门缓冲期）', est: 1.5 },
          { text: '如果需要打电话沟通，先在备忘录写下开场白：「您好我想预约一下…」', est: 1.5 },
          { text: '一键提交预约（或拨通电话照着字念完那两句话）', est: 2 },
          { text: '把成功页面截屏保存，悬在心里的石头终于落地！', est: 1 }
        ]
      },

      generic: {
        1: [
          { text: '清出眼前操作空间，准备好「' + title + '」所需的工具/页面', est: 2 },
          { text: '开启 10 分钟免打扰，专注推进最核心的一小块动作', est: 10 },
          { text: '收尾保存当前进度，记录下一步衔接点', est: 2 }
        ],
        2: [
          { text: '把无关网页/杂物移开，只打开与「' + title + '」直接相关的界面或物品', est: 1 },
          { text: '先花 3 分钟做最没有难度的热身准备部分', est: 3 },
          { text: '集中火力搞定核心主体部分（做到 60 分及格线即可！）', est: 8 },
          { text: '确认关键结果已落袋，收尾打勾', est: 2 }
        ],
        3: [
          { text: '深吸一口气，把「' + title + '」需要的东西拿到伸手可及处', est: 1 },
          { text: '允许自己只做 2 分钟：先完成最表层、不用动脑的开头动作', est: 2 },
          { text: '顺着惯性处理中间最关键的那一小步（卡住就跳过细节先搭架子）', est: 5 },
          { text: '快速检查有没有硬伤，做到「能交差/能用」就果断停手', est: 3 },
          { text: '保存成果或归位物品，给自己发一颗多巴胺星星！', est: 1 }
        ],
        4: [
          { text: '先别想整件事多庞大！只把「' + title + '」要用到的第 1 样工具/网页打开放着', est: 1, ice: true },
          { text: '给自己定个超低标准：接下来 2 分钟只做最容易的边缘小动作', est: 2 },
          { text: '把脑子里乱转的念头收回来，动手完成第一个可见的小进展', est: 4 },
          { text: '趁着启动惯性再往前推进一小段核心内容', est: 4 },
          { text: '拒绝完美主义内耗，完成核心 80% 即视为大获全胜', est: 2 },
          { text: '收尾确认，划掉这张积压卡片！', est: 1 }
        ],
        5: [
          { text: '【零阻力 30秒破冰】别管结果完不完美！只把「' + title + '」相关的页面打开（或把物品拿到手边）看一眼', est: 0.5, ice: true },
          { text: '告诉大脑「我只做 1 分钟，随时允许停下」，动手碰一下最简单的开头', est: 1 },
          { text: '完成第一个肉眼可见的微小动作（哪怕只是写一行字 / 挪动一件东西）', est: 2 },
          { text: '开启下方「🙈 隧道单步模式」看着红色时间圆盘无压力推进 5 分钟', est: 5 },
          { text: '跳过所有让人纠结的细枝末节，先把主干部分跑通到 60 分', est: 3 },
          { text: '做个简单收尾留痕，确保不用返工', est: 1.5 },
          { text: '拍拍自己的肩膀！你刚刚又靠微步骤打赢了一次执行瘫痪！', est: 0.5 }
        ]
      }
    };

    var chosen = map[category] || map.generic;
    // 若某些分类简写了 2 级和 4 级，用邻近等级优雅插值补齐
    if (!chosen[2]) {
      chosen[2] = chosen[3].slice(0, 4);
    }
    if (!chosen[4]) {
      var base5 = chosen[5];
      chosen[4] = base5.slice(0, 6).map(function (s, idx) {
        return {
          text: idx === 0 ? s.text.replace('【零阻力 30秒破冰】', '') : s.text,
          est: s.est,
          ice: idx === 0
        };
      });
    }
    return chosen;
  }

  // 主入口：将一段混乱的 Brain Dump 聊天文本切分为多张独立行动卡
  function parseBrainDump(rawText) {
    var input = (rawText || '').trim();
    if (!input) return [];

    var defaultSpice = detectRecommendedSpice(input);

    // 第一步：在强连接词与句末标点处做初步切分
    var normalized = input
      .replace(/\r\n/g, '\n')
      .replace(/([，,。；;！!\n]+)\s*(还要|顺便|另外|还有|接着|然后|同时|并且|以及|还得|再去|再把)/g, '\n$2')
      .replace(/[。；;！!\n]+/g, '\n');

    var primarySegments = normalized.split('\n').map(function (s) { return s.trim(); }).filter(Boolean);

    // 第二步：对较长的逗号并列句做智能二次切分（若逗号前后是两个不同领域的具体动作则拆开，纯背景/情绪则合并）
    var refinedClauses = [];
    primarySegments.forEach(function (seg) {
      var commaParts = seg.split(/[，,]+/).map(function (p) { return p.trim(); }).filter(Boolean);
      if (commaParts.length <= 1) {
        refinedClauses.push(seg);
        return;
      }

      var buffer = commaParts[0];
      for (var i = 1; i < commaParts.length; i++) {
        var nextPart = commaParts[i];
        var catA = detectCategory(buffer);
        var catB = detectCategory(nextPart);
        var nextIsContext = isPureContextOrEmotionClause(nextPart);
        var bufIsContext = isPureContextOrEmotionClause(buffer);

        // 如果前一段只是背景（如“明天上午九点考试”），合并到后一段具体动作
        if (bufIsContext || buffer.length <= 5) {
          buffer = buffer + '，' + nextPart;
        } else if (nextIsContext) {
          // 后一段是纯情绪或纯截止时间补充（如“今天下班前财务截止”），合并进当前动作保留时间词！
          buffer = buffer + '，' + nextPart;
        } else if (catA !== 'generic' && catB !== 'generic' && catA !== catB) {
          // 两个不同类别的明确动作（如“衣服堆满半张床” + “桌上还有三个外卖盒没扔”）-> 拆成独立卡片！
          refinedClauses.push(buffer);
          buffer = nextPart;
        } else if (/^(?:还要|顺便|还得|另外|以及)/.test(nextPart)) {
          refinedClauses.push(buffer);
          buffer = nextPart;
        } else {
          buffer = buffer + '，' + nextPart;
        }
      }
      if (buffer) refinedClauses.push(buffer);
    });

    // 第三步：再次扫描，防止出现尾部孤立纯情绪子句
    var mergedClauses = [];
    for (var j = 0; j < refinedClauses.length; j++) {
      var cur = refinedClauses[j];
      if (mergedClauses.length > 0 && isPureContextOrEmotionClause(cur)) {
        mergedClauses[mergedClauses.length - 1] += '，' + cur;
      } else {
        mergedClauses.push(cur);
      }
    }

    // 第四步：生成结构化行动卡对象
    var now = Date.now();
    return mergedClauses.map(function (clause, index) {
      var title = cleanTaskTitle(clause);
      var category = detectCategory(clause);
      var meta = CATEGORY_META[category] || CATEGORY_META.generic;
      var timeInfo = extractTimeAndUrgency(clause);
      var cardSpice = detectRecommendedSpice(clause);
      if (defaultSpice === 5 && cardSpice < 4) cardSpice = 4;

      return {
        id: 'card_' + now + '_' + index + '_' + Math.random().toString(36).slice(2, 6),
        title: title,
        rawClause: clause,
        category: category,
        icon: meta.icon,
        categoryTag: meta.tag,
        timeBadge: timeInfo.timeBadge,
        urgency: timeInfo.urgency,
        urgencyLabel: timeInfo.urgencyLabel,
        spiceLevel: cardSpice,
        steps: buildStepsForSpice(category, title, clause, cardSpice),
        createdAt: now + index,
        completed: false
      };
    });
  }

  // =========================================================================
  // 💬 Goblin.tools 风格：社恐语气判官 & 高情商不卑不亢回复生成器 (RSD 脱敏引擎)
  // =========================================================================
  function analyzeToneAndReply(rawMessage, relation) {
    var msg = (rawMessage || '').trim();
    var rel = relation || 'boss';
    var relNameMap = {
      boss: '上级/老板',
      colleague: '平级同事',
      client: '甲方/客户',
      friend: '朋友/熟人'
    };
    var relLabel = relNameMap[rel] || '对方';

    if (!msg) {
      return null;
    }

    // 语义特征模式匹配
    var isShortPeriod = /^(?:好的|好|嗯|收到|知道了|行|哦|可以)[。.]?$/.test(msg);
    var isVagueAuthority = /看着办|自己定|你决定|随便吧|抓紧|尽快/.test(msg);
    var isMeetingCall = /来.*(?:趟|一下|聊聊|办公室|会议室)|看过了.*聊|谈一下|打个电话/.test(msg);
    var isUrgingLate = /怎么现在才|还没好吗|在催|什么时候能|进度怎么|还没发|怎么回事/.test(msg);
    var isPassiveSigh = /行吧|算了|先这样吧?|也行吧|那好吧|辛苦了?[。.]?$/.test(msg);
    var hasHarshPunct = /\?{2,}|？{2,}|!{2,}|！{2,}|到底/.test(msg);

    var angerScore = 18;
    var toneBadge = '🧊 职场极简中性 · 非针对个人';
    var rsdIllusion = '“完了完了，字这么少还冷冰冰的，肯定是对我极度不满，在心里给我判死刑了！”';
    var objectiveTruth = '对方大概率正忙着处理多线事务或走路打字，只回复核心信息提高效率，完全没有生气的潜台词。';
    var calmingTip = 'ADHD 的「拒绝敏感性焦虑（RSD）」会把中性简短信号放大 10 倍。请按字面意思接收，不需要过度道歉！';
    var replies = [];

    if (isShortPeriod) {
      angerScore = 8;
      toneBadge = '🟢 安全确认信号 · 纯输入法句号习惯';
      rsdIllusion = '“特意打个句号『好的。』是不是在阴阳怪气？是不是嫌我烦了？！”';
      objectiveTruth = '92% 的职场人（尤其是管理层或用电脑端敲字的人）句末带句号纯粹是标点肌肉记忆，代表「已阅知悉，无需再回」，是最省心的绿灯信号！';
      calmingTip = '如果对方只是确认收到你的汇报，你甚至不需要再回一个表情包开启死循环，直接安心去做别的事即可。';
      replies = [
        {
          style: '⚡ 零内耗免回/极简收尾（最推荐）',
          text: '（如果上文是你汇报完毕，此刻直接不回或点个👍表情即可；若需接话可发：）好嘞，那我按这个节奏推进，有节点再同步您。'
        },
        {
          style: '🛡️ 稳重闭环风',
          text: '明白，那我先去落实细节，预计阶段性完成后第一时间发您过目。'
        },
        {
          style: '🌿 温和轻快风',
          text: '好哒收到！我去安排啦～'
        }
      ];
    } else if (isMeetingCall) {
      angerScore = 24;
      toneBadge = '📋 当面高效对齐 · 嫌打字说不清';
      rsdIllusion = '“突然叫我去会议室/聊一下，是不是方案写得像垃圾要当面批斗我了？！”';
      objectiveTruth = '文档涉及多个细节分支时，打字来回沟通要半小时，当面聊 5 分钟就能敲定方向。叫你去聊说明方案已经有讨论基础了！';
      calmingTip = '出发前只需带上一支笔和笔记本（哪怕不记，拿在手里也能给你极强的心理安全感）。';
      replies = [
        {
          style: '🛡️ 稳重专业风（顺手摸清议题降焦虑）',
          text: '好的收到！我准时过去，顺便带上原稿和修改记录。请问有哪一块需要我提前再补充组数据吗？'
        },
        {
          style: '🌿 温和积极风',
          text: '好嘞，下午3点我准时到会议室，正好也有两个细节想跟您当面确认下方向～'
        },
        {
          style: '⚡ 干练确认风',
          text: '收到，下午3点准时到。'
        }
      ];
    } else if (isUrgingLate) {
      angerScore = 56;
      toneBadge = '⏰ 进度焦虑催促 · 对事不对人';
      rsdIllusion = '“天塌了！大家肯定都觉得我是个彻底不靠谱的废物，我没脸见人了！”';
      objectiveTruth = relLabel + '此刻承受着上游（客户/老板）的催促压力，他急需的是「一句话能交差的确定时间点」，而不是听你长篇大论解释为什么晚了。';
      calmingTip = '黄金法则：1句简短致歉 + 立刻给出现状百分比 + 精确到几点几分交付。只要给了确定性，对方焦虑瞬间消退 80%！';
      replies = [
        {
          style: '🛡️ 稳重救火风（给足确定性·瞬间灭火）',
          text: '抱歉刚集中处理核心卡点晚回了！目前主体已完成约 80%，今天【17:30】前准时把完整版发出来，请放心。'
        },
        {
          style: '🌿 真诚协作风（给对方递话术交差）',
          text: '不好意思久等了！刚才在核对最后几组数据，您可以先同步客户今天下班前必出结果，我半小时内先把初稿发您看一眼。'
        },
        {
          style: '⚡ 极简止损风（不废话直接给结果预期）',
          text: '抱歉刚看到消息，已经在收尾阶段了，预计 40 分钟后直接发群里/发您邮箱。'
        }
      ];
    } else if (isVagueAuthority) {
      angerScore = 30;
      toneBadge = '🌫️ 模糊甩手授权 · 需要做选择题';
      rsdIllusion = '“说『你看着办吧』是不是在给我挖坑？万一办砸了又要怪我自作主张！”';
      objectiveTruth = '对方此刻决策带宽已满，懒得从零思考细节，希望你直接给出一个倾向性方案让他拍板说「行」。';
      calmingTip = '破解「看着办」的万能公式：直接说出你的默认执行方案 + 截止时间，把问答题变成免答默认题！';
      replies = [
        {
          style: '🛡️ 稳重控场风（反客为主给默认方案）',
          text: '明白！那我优先按【方案A：稳妥保进度】往下推，今天下午前把结果同步您；如您有其他倾向随时喊我调整。'
        },
        {
          style: '🌿 温和确认风（二选一降低对方思考成本）',
          text: '好嘞，目前看走常规流程最快，我先按这个口径今天内处理掉，搞定后跟您报备一声～'
        },
        {
          style: '⚡ 干练承接风',
          text: '收到，那我这边直接拍板推进了，今天内给您结果反馈。'
        }
      ];
    } else if (isPassiveSigh) {
      angerScore = 38;
      toneBadge = '😮‍💨 妥协收尾信号 · 略带疲惫但已翻篇';
      rsdIllusion = '“说『行吧先这样』肯定是对结果超级失望，在心里给我记黑账了！”';
      objectiveTruth = '这代表受限于客观条件或时间，对方决定接受当前阶段性方案、不再继续纠结。这是「结案翻篇」信号，千万别追问“您是不是不满意”！';
      calmingTip = '大方接住对方的「辛苦」，体面收尾并留一个温和的后续优化口子即可。';
      replies = [
        {
          style: '🛡️ 大方得体风（体面结案不内耗）',
          text: '好的明白，那现阶段先按这版落地跑起来；后续使用中如果有新反馈，我们随时再迭代微调，您也辛苦啦！'
        },
        {
          style: '🌿 温和台阶风',
          text: '好嘞，感谢理解！我先把这版收尾归档，后面有需要补充的地方您随时叫我～'
        },
        {
          style: '⚡ 清爽边界风',
          text: '好的收到，那就先按此执行，辛苦！'
        }
      ];
    } else if (hasHarshPunct) {
      angerScore = 68;
      toneBadge = '🔥 情绪急躁信号 · 先隔离情绪只回事实';
      rsdIllusion = '“对方发火了！我要么吓得不敢打开软件，要么想写八百字小论文证明不是我的错！”';
      objectiveTruth = '连环问号/感叹号说明对方当下情绪控场较弱或遇到了突发状况。此时你的情绪越稳、回复越聚焦客观解决方案，越显专业可靠。';
      calmingTip = '把对方的感叹号在脑海里自动替换成句号。不争辩情绪，只对齐「现状 + 解决动作」。';
      replies = [
        {
          style: '🛡️ 不卑不亢专业风（定海神针式回复）',
          text: '收到，我刚核查了一下具体情况：目前卡在【XX环节】，我已采取【补救动作】，预计【具体时间】前恢复正常并同步您结果。'
        },
        {
          style: '🌿 降温安抚风',
          text: '理解您的着急，这事我马上最高优跟进处理！十分钟内先给您一个确切的排查反馈。'
        },
        {
          style: '⚡ 冷静边界风',
          text: '正在核实处理中，核对清楚数据后第一时间给您准确答复（约15分钟内）。'
        }
      ];
    } else {
      angerScore = 15;
      toneBadge = '🌤️ 常规事务沟通 · 情绪平稳';
      rsdIllusion = '“他没加波浪号也没发表情包，是不是对我有意见、觉得我不好相处？”';
      objectiveTruth = '在成年人工作与日常沟通中，不加表情包直接说事是最普遍的省电模式，代表关系正常、沟通顺畅。';
      calmingTip = '无需逐字揣摩弦外之音，直接回应核心事项就能轻松过关！';
      replies = [
        {
          style: '🛡️ 稳重得体风（职场百搭）',
          text: '好的收到，您说的这点我记下了，我这边整理推进一下，有进展及时跟您同步。'
        },
        {
          style: '🌿 温和亲切风（拉近距离不讨好）',
          text: '明白啦！感谢提醒，我这就去安排处理，弄好后发您确认～'
        },
        {
          style: '⚡ 干练清爽风（省时高效）',
          text: '收到，没问题，我来跟进落实。'
        }
      ];
    }

    return {
      original: msg,
      relationLabel: relLabel,
      angerScore: angerScore,
      toneBadge: toneBadge,
      rsdIllusion: rsdIllusion,
      objectiveTruth: objectiveTruth,
      calmingTip: calmingTip,
      replies: replies
    };
  }

  // =========================================================================
  // 🤖 可选增强：挂载用户自定义 OpenAI 兼容 LLM API (如 DeepSeek / OpenAI)
  // 若未启用或网络异常，100% 无缝使用上方本地即时引擎
  // =========================================================================
  async function parseBrainDumpWithOptionalLLM(rawText, llmConfig) {
    var localCards = parseBrainDump(rawText);
    if (!llmConfig || !llmConfig.enabled || !llmConfig.apiKey || !llmConfig.baseUrl) {
      return { cards: localCards, source: 'local' };
    }

    try {
      var endpoint = llmConfig.baseUrl.replace(/\/+$/, '') + '/chat/completions';
      var controller = new AbortController();
      var timer = setTimeout(function () { controller.abort(); }, 8500);

      var prompt = [
        '你是专为ADHD人群设计的「脑雾破冰微步骤拆解专家」。请把用户的焦虑倾倒文本拆分为独立任务JSON数组。',
        '严格返回纯JSON格式：{"tasks":[{"title":"简短行动标题","timeBadge":"时间词或空串","urgency":"critical|high|medium|normal","steps5":["第1步必须是零阻力30秒破冰动作","第2步","第3步","第4步","第5步","第6步"]}]}',
        '用户输入：' + rawText
      ].join('\n');

      var res = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': 'Bearer ' + llmConfig.apiKey
        },
        body: JSON.stringify({
          model: llmConfig.model || 'gpt-4o-mini',
          temperature: 0.4,
          messages: [{ role: 'user', content: prompt }]
        }),
        signal: controller.signal
      });
      clearTimeout(timer);

      if (!res.ok) throw new Error('HTTP ' + res.status);
      var data = await res.json();
      var content = (((data.choices || [])[0] || {}).message || {}).content || '';
      var jsonMatch = content.match(/\{[\s\S]*\}/);
      if (!jsonMatch) throw new Error('Invalid JSON');
      var parsed = JSON.parse(jsonMatch[0]);
      if (!parsed.tasks || !parsed.tasks.length) throw new Error('Empty tasks');

      var now = Date.now();
      var urgencyMap = {
        critical: '🔥 紧迫死线',
        high: '⚡ 优先处理',
        medium: '📅 近期节点',
        normal: '🌱 随时破冰'
      };
      var aiCards = parsed.tasks.map(function (t, idx) {
        var cat = detectCategory(t.title || rawText);
        var meta = CATEGORY_META[cat] || CATEGORY_META.generic;
        var stepsArr = Array.isArray(t.steps5) && t.steps5.length >= 3 ? t.steps5 : null;
        var card = {
          id: 'card_ai_' + now + '_' + idx,
          title: t.title || '破冰行动',
          rawClause: t.title || rawText,
          category: cat,
          icon: meta.icon,
          categoryTag: meta.tag + ' · AI',
          timeBadge: t.timeBadge || '',
          urgency: urgencyMap[t.urgency] ? t.urgency : 'normal',
          urgencyLabel: urgencyMap[t.urgency] || '🌱 随时破冰',
          spiceLevel: 5,
          aiCustomSteps5: stepsArr,
          steps: stepsArr
            ? stepsArr.map(function (st, sIdx) {
                return {
                  id: 'st_ai_' + sIdx + '_' + Math.random().toString(36).slice(2, 6),
                  text: sIdx === 0 && st.indexOf('破冰') === -1 ? '【零阻力 30秒破冰】' + st : st,
                  estMinutes: sIdx === 0 ? 0.5 : 2,
                  isIcebreaker: sIdx === 0,
                  done: false
                };
              })
            : buildStepsForSpice(cat, t.title || '行动', rawText, 5),
          createdAt: now + idx,
          completed: false
        };
        return card;
      });
      return { cards: aiCards, source: 'llm' };
    } catch (err) {
      return { cards: localCards, source: 'local_fallback' };
    }
  }

  global.UnfreezeDecomposer = {
    BRAIN_DUMP_PRESETS: BRAIN_DUMP_PRESETS,
    TONE_PRESETS: TONE_PRESETS,
    parseBrainDump: parseBrainDump,
    parseBrainDumpWithOptionalLLM: parseBrainDumpWithOptionalLLM,
    buildStepsForSpice: buildStepsForSpice,
    analyzeToneAndReply: analyzeToneAndReply
  };
})(typeof window !== 'undefined' ? window : globalThis);
