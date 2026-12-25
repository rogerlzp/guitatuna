(function () {
  "use strict";

  // v2.0 精修正式版增强元数据（无论 HTTP 加载 ../manifest.json 还是 file:// 离线兜底均自动挂载）
  const V2_UPGRADE_SPECS = {
    "01-diet-scanner": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "EAN-13 商品条形码云库秒查 + 拍照众包飞轮 + A/B 付费墙",
      v2Tags: ["条码云库秒查", "众包入库飞轮"]
    },
    "02-focus-brick": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "Android 原生锁机 APK (UsageStats+无障碍) + NFC 标签解锁 + 小组件",
      v2Tags: ["原生签名APK", "NFC一碰解锁"]
    },
    "03-swipe-clean": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "Android MediaStore 真机相册扫描与系统级物理删除签名 APK",
      v2Tags: ["原生签名APK", "MediaStore真删"]
    },
    "04-luban-screw": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "鲁班古建工坊局外养成系统 + 微信/抖音原生可提审小游戏包",
      v2Tags: ["古建工坊养成", "微信小游戏工程"]
    },
    "05-goose-market": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "童年小卖部进货经营 + 全网省份实时战力云榜 + 微信群分享卡",
      v2Tags: ["小卖部经营", "全网省份云榜"]
    },
    "06-desk-backpack": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "打工职级晋升永久天赋树 + 微信/抖音原生可提审小游戏包",
      v2Tags: ["职级晋升天赋树", "微信小游戏工程"]
    },
    "07-adhd-unfreeze": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "Onboarding 痛点诊断问卷 + 全链路漏斗埋点 + A/B 买断实验舱",
      v2Tags: ["痛点诊断漏斗", "A/B买断实验"]
    },
    "08-pawsync-meds": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "6 位房间码多机实时家庭云同步 + 免安装宠托师协助打卡 H5 看板",
      v2Tags: ["家庭实时云同步", "免装宠托看板"],
      passUrl: "./pass.html?code=DEMO88",
      passLabel: "免装看板"
    },
    "09-lesson-ledger": {
      v2Badge: "v2.0 精修正式版",
      v2Highlight: "云端课时防篡改同步 + 家长/学员免安装实时消课核对卡 H5",
      v2Tags: ["云端实时台账", "免装消课核对卡"],
      passUrl: "./pass.html?code=PASS88",
      passLabel: "核对卡"
    }
  };

  const FALLBACK_MANIFEST = {
    tracks: [
      {
        id: "market-clones",
        badge: "赛道一 · 应用市场爆款微创新",
        title: "高 MRR 独立工具 App（短视频视觉裂变 + 订阅/买断）",
        description: "对标 App Store / Google Play 月流水 $50K–$2M+ 的现象级单品，聚焦极简高频动作与强视觉反馈。"
      },
      {
        id: "mini-games",
        badge: "赛道二 · 微信/抖音/海外超休闲小游戏",
        title: "IAA 激励广告爆款小游戏（3秒上手 + 局外养成长留闭环）",
        description: "对标微信/抖音畅销与飙升榜核心玩法，自带程序化关卡生成、局外经营养成与原生微信提审工程包。"
      },
      {
        id: "reddit-painpoints",
        badge: "赛道三 · Reddit 社区高赞求开发刚需",
        title: "反订阅疲劳 · Local-First + 轻量云协同垂直工具",
        description: "提炼自 r/SomebodyMakeThis、r/ADHD、r/AppIdeas 常年高赞痛点，支持本地优先与 6 位房间码免注册跨端协同。"
      }
    ],
    apps: [
      {
        id: "01-diet-scanner",
        number: "01",
        track: "market-clones",
        name: "食安秒扫 SafeBite",
        subtitle: "痛风/控糖/过敏原配料表与条形码秒级排雷",
        icon: "食",
        accent: "#2D6A4F",
        path: "../apps/01-diet-scanner/index.html",
        benchmark: "Cal AI ($2M+ MRR) / Yuka",
        monetization: "每日免费 5 次 + A组年卡订阅 (¥98/年) vs B组终身买断",
        channel: "小红书 / 抖音 / TikTok 实测超市配料表排雷短视频",
        hook: "“原来无糖酸奶和火锅浓汤宝里藏着这3种升尿酸刺客！一扫条码秒现形”",
        tags: ["人群画像排雷", "300+成分词典", "菜单/配料扫描", "平替推荐"]
      },
      {
        id: "02-focus-brick",
        number: "02",
        track: "market-clones",
        name: "硬核断网锁 BrickLock",
        subtitle: "NFC/物理信物解锁 + Android 底层拦截锁机",
        icon: "锁",
        accent: "#f59e0b",
        path: "../apps/02-focus-brick/index.html",
        benchmark: "Quittr ($500K+ MRR) / Brick / Opal",
        monetization: "硬付费墙 3 天免费试用 + 年度订阅 (¥128/年) 或实体 NFC 套装",
        channel: "TikTok / B站 / 小红书 考研考公自律挑战与戒熬夜打卡",
        hook: "“把 NFC 解锁贴在客厅冰箱上后，我彻底戒掉了凌晨两点躺床上刷手机的毛病”",
        tags: ["玄关信物解锁", "无障碍真锁机", "大脑恢复里程碑", "桌面小组件"]
      },
      {
        id: "03-swipe-clean",
        number: "03",
        track: "market-clones",
        name: "滑滑清相册 SwipePurge",
        subtitle: "探探式左滑删废片 + 真机 MediaStore 相册清理",
        icon: "清",
        accent: "#C49A45",
        path: "../apps/03-swipe-clean/index.html",
        benchmark: "SwipeWipe (工具榜常青爆款)",
        monetization: "每日免费 20 张 + 一次性买断 (¥28) 或周卡引流",
        channel: "小红书 / Reels 解压清理手机内存前后对比视频",
        hook: "“零云端上传！像刷探探一样左滑删照片，10分钟清出 12GB 手机真实闪存”",
        tags: ["纯本地dHash指纹", "左滑删右滑留", "模糊/连拍聚类", "释放空间战报"]
      },
      {
        id: "04-luban-screw",
        number: "04",
        track: "mini-games",
        name: "榫卯打螺丝 Screw Jam",
        subtitle: "多层刚体物理拆板 + 鲁班古建工坊局外修缮",
        icon: "榫",
        accent: "#ef4444",
        path: "../apps/04-luban-screw/index.html",
        benchmark: "微信《打螺丝》/ 海外 Screw Jam",
        monetization: "纯 IAA 激励视频（+1缓冲孔 / 敲碎木板 / 双倍古建建材）",
        channel: "微信小游戏裂变 + 抖音达人“最后一步死局”录屏切片推广",
        hook: "“第一关3秒过，第二关据说只有 1% 的理科生能不加孔通关！”",
        tags: ["2D刚体悬挂物理", "逆向可解关卡器", "520关渐进卡点", "ASMR金属木音"]
      },
      {
        id: "05-goose-market",
        number: "05",
        track: "mini-games",
        name: "翻翻小卖部 · 童年杂货铺",
        subtitle: "限时立体翻找三消 + 街坊顾客订单与全网省份榜",
        icon: "铺",
        accent: "#c85a32",
        path: "../apps/05-goose-market/index.html",
        benchmark: "头部物理翻找三消 + 小卖部顾客订单经营",
        monetization: "限次激励道具（每关限用：移出3格×1 / 自动凑对×1 / 超级翻找×2 / 复活×1）",
        channel: "抖音直播连麦互动 + 微信群“为本省上分”战力卡分享助力",
        hook: "“在满筐无品牌童年零食里翻出街坊订单要的干脆面和汽水！限时三星冲榜”",
        tags: ["限时三星挑战", "3格暂存与限次道具", "36种原创怀旧物", "顾客订单经营"]
      },
      {
        id: "06-desk-backpack",
        number: "06",
        track: "mini-games",
        name: "工位背包保卫战",
        subtitle: "背包格子二合一整理 + 职场肉鸽割草与晋升天赋树",
        icon: "包",
        accent: "#b67c3b",
        path: "../apps/06-desk-backpack/index.html",
        benchmark: "《花园特攻》/《背包乱斗》轻量化版",
        monetization: "IAA + 混合变现（看广告刷新神装商店 / 额外扩容格子 / 双倍津贴）",
        channel: "B站 / 抖音 / TapTap 打工人玩梗短视频与高爽感弹幕切片",
        hook: "“把冰美式和机械键盘合成为Lv.5神装，一人守住工位怒怼漫天Bug怪！”",
        tags: ["异形网格收纳", "二合一升阶羁绊", "多波次弹幕割草", "肉鸽词条三选一"]
      },
      {
        id: "07-adhd-unfreeze",
        number: "07",
        track: "reddit-painpoints",
        name: "脑雾破冰 Unfreeze",
        subtitle: "ADHD 聊天式随手记拆微步骤 + 渐进强提醒链",
        icon: "破",
        accent: "#D64527",
        path: "../apps/07-adhd-unfreeze/index.html",
        benchmark: "r/ADHD 常年高赞需求 + Goblin.tools 进化版",
        monetization: "无订阅反割韭菜定位：基础免费 + 一次性买断 Pro ($6.99 / ¥38)",
        channel: "Reddit (r/ADHD, r/ProductivityApps) + 小红书 ADHD 互助圈口碑冷启动",
        hook: "“专为‘滑掉闹钟就忘光、看到大任务就瘫痪’的大脑设计的破冰器”",
        tags: ["聊天流BrainDump", "5 档启动阻力拆解", "渐进式连环闹钟", "视觉时间盲区盘"]
      },
      {
        id: "08-pawsync-meds",
        number: "08",
        track: "reddit-painpoints",
        name: "毛孩子喂药看板 PawSync",
        subtitle: "多宠家庭用药防重喂云同步看板与免装宠托打卡页",
        icon: "宠",
        accent: "#f97316",
        path: "../apps/08-pawsync-meds/index.html",
        benchmark: "r/SomebodyMakeThis & r/cats 高赞求开发刚需",
        monetization: "单宠免费 + 多宠家庭终身买断 ($7.99 / ¥45)",
        channel: "Reddit (r/cats, r/dogs) / 小红书养宠生病护理经验帖自然种草",
        hook: "“再也不用每天在家庭群问‘早上到底喂没喂老二吃消炎药？’了”",
        tags: ["多宠防重喂看板", "复杂疗程排期", "余药库存预警", "一键生成宠托卡"]
      },
      {
        id: "09-lesson-ledger",
        number: "09",
        track: "reddit-painpoints",
        name: "消课印章本 PunchPass",
        subtitle: "独立私教/器乐老师课时台账、手写签字与免装核对卡",
        icon: "印",
        accent: "#14b8a6",
        path: "../apps/09-lesson-ledger/index.html",
        benchmark: "r/AppIdeas 个体手艺人去中心化口袋台账",
        monetization: "5名学员内免费 + 专业版买断 (¥68) 无年费无抽成",
        channel: "小红书独立私教/钢琴吉他老师圈 + Reddit r/personaltraining",
        hook: "“下课让学员在手机上签个名盖个章，一键发免装核对卡，告别课时扯皮”",
        tags: ["仪式感盖章消课", "压感手写签字板", "低余量续费提醒", "一键导出对账单"]
      }
    ]
  };

  // file:// 离线容灾基线数据（与 backend/cloud_api.py SEED_FUNNEL_BASELINES 完全同源）
  const OFFLINE_FUNNEL_STORE = {
    rows: [
      { app_id: "01-diet-scanner", installs: 1280, onboarding_done: 1062, aha_reached: 934, paywall_views: 690, conversions_a: 52, views_a: 350, conversions_b: 31, views_b: 340, ad_watches: 0, d1_ret: 44.2, d7_ret: 18.6 },
      { app_id: "02-focus-brick", installs: 1450, onboarding_done: 1189, aha_reached: 986, paywall_views: 840, conversions_a: 68, views_a: 420, conversions_b: 46, views_b: 420, ad_watches: 0, d1_ret: 47.8, d7_ret: 21.4 },
      { app_id: "03-swipe-clean", installs: 1620, onboarding_done: 1410, aha_reached: 1296, paywall_views: 920, conversions_a: 49, views_a: 460, conversions_b: 78, views_b: 460, ad_watches: 0, d1_ret: 39.5, d7_ret: 14.9 },
      { app_id: "04-luban-screw", installs: 3400, onboarding_done: 3260, aha_reached: 3090, paywall_views: 0, conversions_a: 0, views_a: 0, conversions_b: 0, views_b: 0, ad_watches: 4820, d1_ret: 46.5, d7_ret: 17.8 },
      { app_id: "05-goose-market", installs: 4120, onboarding_done: 3950, aha_reached: 3710, paywall_views: 0, conversions_a: 0, views_a: 0, conversions_b: 0, views_b: 0, ad_watches: 6390, d1_ret: 49.1, d7_ret: 19.3 },
      { app_id: "06-desk-backpack", installs: 2890, onboarding_done: 2630, aha_reached: 2410, paywall_views: 0, conversions_a: 0, views_a: 0, conversions_b: 0, views_b: 0, ad_watches: 4510, d1_ret: 43.8, d7_ret: 22.7 },
      { app_id: "07-adhd-unfreeze", installs: 980, onboarding_done: 842, aha_reached: 764, paywall_views: 510, conversions_a: 22, views_a: 255, conversions_b: 44, views_b: 255, ad_watches: 0, d1_ret: 45.0, d7_ret: 20.1 },
      { app_id: "08-pawsync-meds", installs: 760, onboarding_done: 654, aha_reached: 592, paywall_views: 390, conversions_a: 18, views_a: 195, conversions_b: 35, views_b: 195, ad_watches: 0, d1_ret: 51.2, d7_ret: 26.8 },
      { app_id: "09-lesson-ledger", installs: 640, onboarding_done: 563, aha_reached: 518, paywall_views: 340, conversions_a: 16, views_a: 170, conversions_b: 39, views_b: 170, ad_watches: 0, d1_ret: 54.6, d7_ret: 31.5 }
    ],
    recent_events: [
      { app_id: "09-lesson-ledger", event_name: "purchase_converted", variant: "B", meta_json: '{"plan":"lifetime_68","channel":"xiaohongshu"}', created_at: Math.floor(Date.now() / 1000) - 18 },
      { app_id: "08-pawsync-meds", event_name: "aha_moment", variant: "B", meta_json: '{"action":"room_synced_DEMO88"}', created_at: Math.floor(Date.now() / 1000) - 42 },
      { app_id: "05-goose-market", event_name: "ad_watched", variant: "A", meta_json: '{"placement":"revive_slot_plus_3"}', created_at: Math.floor(Date.now() / 1000) - 65 },
      { app_id: "02-focus-brick", event_name: "paywall_view", variant: "A", meta_json: '{"trigger":"nfc_lock_setup"}', created_at: Math.floor(Date.now() / 1000) - 94 },
      { app_id: "01-diet-scanner", event_name: "aha_moment", variant: "A", meta_json: '{"ean":"6901028075015","risk":"high_purine"}', created_at: Math.floor(Date.now() / 1000) - 130 },
      { app_id: "06-desk-backpack", event_name: "onboarding_complete", variant: "A", meta_json: '{"wave":1}', created_at: Math.floor(Date.now() / 1000) - 175 }
    ]
  };

  const EVENT_LABELS = {
    app_open: "app_open (激活打开)",
    onboarding_complete: "onboarding_complete (完成问卷)",
    aha_moment: "aha_moment (核心Aha达成)",
    paywall_view: "paywall_view (触发付费墙)",
    purchase_converted: "purchase_converted (付费成交)",
    ad_watched: "ad_watched (看完激励视频)"
  };

  const state = {
    manifest: FALLBACK_MANIFEST,
    activeView: "studio", // 'studio' | 'bi' | 'delivery'
    activeTrack: "all",
    query: "",
    selectedAppId: "01-diet-scanner",
    wideMode: false,
    cloudOnline: false,
    biSort: "score", // 'score' | 'installs' | 'id'
    biData: null,
    pollTimer: null,
    burstRunning: false
  };

  function escapeHtml(str) {
    return String(str == null ? "" : str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  let toastTimer = null;
  function showToast(msg) {
    const el = document.getElementById("portal-toast");
    if (!el) return;
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      el.classList.remove("show");
    }, 2400);
  }

  async function copyTextSafe(text) {
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(text);
        return true;
      }
    } catch (_) {}
    try {
      const ta = document.createElement("textarea");
      ta.value = text;
      ta.style.position = "fixed";
      ta.style.opacity = "0";
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
      return true;
    } catch (_) {
      return false;
    }
  }

  function enrichManifest(raw) {
    const base = raw && Array.isArray(raw.apps) ? raw : FALLBACK_MANIFEST;
    base.apps = base.apps.map(function (app) {
      const spec = V2_UPGRADE_SPECS[app.id] || {
        v2Badge: "v2.0 精修正式版",
        v2Highlight: "全链路漏斗遥测 + A/B 商业化闭环",
        v2Tags: ["v2.0完全体"]
      };
      return Object.assign({}, app, spec);
    });
    return base;
  }

  async function loadManifest() {
    try {
      const res = await fetch("../manifest.json", { cache: "no-store" });
      if (res.ok) {
        const parsed = await res.json();
        state.manifest = enrichManifest(parsed);
        return;
      }
    } catch (_) {}
    state.manifest = enrichManifest(FALLBACK_MANIFEST);
  }

  // 智能双栖 API 请求器：HTTP 同源直连，file:// 尝试探测本地 9090 后无缝降级离线引擎
  async function apiFetch(path, options) {
    const opts = Object.assign({ cache: "no-store" }, options || {});
    const isHttp = window.location.protocol === "http:" || window.location.protocol === "https:";
    const url = isHttp ? path : "http://127.0.0.1:9090" + path;

    const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = controller
      ? setTimeout(function () {
          controller.abort();
        }, isHttp ? 4500 : 900)
      : null;
    if (controller) {
      opts.signal = controller.signal;
    }

    try {
      const res = await fetch(url, opts);
      if (timer) clearTimeout(timer);
      if (!res.ok) throw new Error("HTTP " + res.status);
      const json = await res.json();
      updateCloudStatus(true);
      return json;
    } catch (err) {
      if (timer) clearTimeout(timer);
      updateCloudStatus(false);
      throw err;
    }
  }

  function updateCloudStatus(online) {
    state.cloudOnline = online;
    const pill = document.getElementById("cloud-status-pill");
    const txt = document.getElementById("cloud-status-text");
    if (!pill || !txt) return;
    pill.classList.toggle("online", online);
    pill.classList.toggle("offline", !online);
    txt.textContent = online
      ? "云端 SQLite WAL 底座实时在线"
      : "离线容灾模式 (Built-in Fallback 已接管)";
  }

  // 与 backend/cloud_api.py 完全一致的离线赛马指数计算器
  function computeOfflineDashboard() {
    const enriched = OFFLINE_FUNNEL_STORE.rows.map(function (r) {
      const copy = Object.assign({}, r);
      const inst = Math.max(1, copy.installs);
      const onbRate = Math.round((copy.onboarding_done / inst) * 1000) / 10;
      const ahaRate = Math.round((copy.aha_reached / inst) * 1000) / 10;
      const convARate = copy.views_a > 0 ? Math.round((copy.conversions_a / copy.views_a) * 1000) / 10 : 0.0;
      const convBRate = copy.views_b > 0 ? Math.round((copy.conversions_b / copy.views_b) * 1000) / 10 : 0.0;
      const totalConv = copy.conversions_a + copy.conversions_b;
      const installToPaid = Math.round((totalConv / inst) * 10000) / 100;
      const adPerUser = Math.round((copy.ad_watches / inst) * 100) / 100;

      const isGame = copy.ad_watches > 0 && copy.paywall_views === 0;
      let horseScore = 0;
      let winnerSummary = "";
      if (isGame) {
        horseScore = Math.min(99, Math.round((copy.d1_ret * 0.85 + copy.d7_ret * 1.6 + adPerUser * 14) * 10) / 10);
        winnerSummary = "IAA 混合变现 (" + adPerUser + " 次激励广告/人)";
      } else {
        const winAb = convBRate > convARate ? "B组(终身买断)" : "A组(3天试用年卡)";
        const bestConv = Math.max(convARate, convBRate);
        horseScore = Math.min(99, Math.round((copy.d1_ret * 0.65 + copy.d7_ret * 1.1 + bestConv * 2.2) * 10) / 10);
        winnerSummary = winAb + " 胜出 (" + bestConv + "% 付费墙转化)";
      }

      copy.onboarding_rate = onbRate;
      copy.aha_rate = ahaRate;
      copy.conv_a_rate = convARate;
      copy.conv_b_rate = convBRate;
      copy.install_to_paid_rate = installToPaid;
      copy.ad_per_user = adPerUser;
      copy.horse_score = horseScore;
      copy.winner_summary = winnerSummary;
      return copy;
    });

    const ranked = enriched.slice().sort(function (a, b) {
      if (b.horse_score !== a.horse_score) return b.horse_score - a.horse_score;
      return b.d7_ret - a.d7_ret;
    });
    const top2Ids = [ranked[0].app_id, ranked[1].app_id];
    enriched.forEach(function (item) {
      item.is_champion = top2Ids.indexOf(item.app_id) !== -1;
    });

    return {
      ok: true,
      apps: enriched,
      champions: top2Ids,
      recent_events: OFFLINE_FUNNEL_STORE.recent_events.slice(0, 25)
    };
  }

  function recordOfflineEvent(appId, eventName, variant, meta) {
    const v = String(variant || "A").toUpperCase() === "B" ? "B" : "A";
    const row = OFFLINE_FUNNEL_STORE.rows.find(function (r) {
      return r.app_id === appId;
    });
    if (row) {
      if (eventName === "app_open") row.installs += 1;
      else if (eventName === "onboarding_complete") row.onboarding_done += 1;
      else if (eventName === "aha_moment") row.aha_reached += 1;
      else if (eventName === "ad_watched") row.ad_watches += 1;
      else if (eventName === "paywall_view") {
        row.paywall_views += 1;
        if (v === "B") row.views_b += 1;
        else row.views_a += 1;
      } else if (eventName === "purchase_converted") {
        if (v === "B") row.conversions_b += 1;
        else row.conversions_a += 1;
      }
    }
    OFFLINE_FUNNEL_STORE.recent_events.unshift({
      app_id: appId,
      event_name: eventName,
      variant: v,
      meta_json: JSON.stringify(meta || {}),
      created_at: Math.floor(Date.now() / 1000)
    });
    if (OFFLINE_FUNNEL_STORE.recent_events.length > 40) {
      OFFLINE_FUNNEL_STORE.recent_events.length = 40;
    }
  }

  async function sendTelemetryEvent(appId, eventName, variant, meta) {
    const payload = {
      app_id: appId,
      event_name: eventName,
      event: eventName,
      variant: variant || "A",
      meta: meta || {}
    };
    try {
      await apiFetch("/api/v1/telemetry/event", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      return true;
    } catch (_) {
      recordOfflineEvent(appId, eventName, variant, meta);
      return false;
    }
  }

  async function fetchBiDashboard(showManualToast) {
    try {
      const data = await apiFetch("/api/v1/telemetry/dashboard");
      if (data && Array.isArray(data.apps)) {
        state.biData = data;
      } else {
        state.biData = computeOfflineDashboard();
      }
    } catch (_) {
      state.biData = computeOfflineDashboard();
    }
    renderBiView();
    if (showManualToast) {
      showToast(
        state.cloudOnline
          ? "已同步云端实时埋点与赛马评分"
          : "ℹ️ 当前为本地离线模式，已刷新内置赛马看板数据"
      );
    }
  }

  function getAppMeta(appId) {
    return (
      state.manifest.apps.find(function (a) {
        return a.id === appId;
      }) || {
        id: appId,
        number: "00",
        name: appId,
        icon: "端",
        accent: "#C49A45"
      }
    );
  }

  // ==================== 视角一：演播厅渲染 ====================
  function getFilteredApps() {
    const q = state.query.trim().toLowerCase();
    return state.manifest.apps.filter(function (app) {
      if (state.activeTrack !== "all" && app.track !== state.activeTrack) {
        return false;
      }
      if (!q) return true;
      const hay = [
        app.name,
        app.subtitle,
        app.benchmark,
        app.monetization,
        app.channel,
        app.v2Highlight,
        ...(app.tags || []),
        ...(app.v2Tags || [])
      ]
        .join(" ")
        .toLowerCase();
      return hay.includes(q);
    });
  }

  function renderCatalog() {
    const container = document.getElementById("tracks-container");
    if (!container) return;
    const filteredApps = getFilteredApps();

    const html = state.manifest.tracks
      .map(function (track) {
        const apps = filteredApps.filter(function (a) {
          return a.track === track.id;
        });
        if (!apps.length) return "";

        const cards = apps
          .map(function (app) {
            const isSelected = app.id === state.selectedAppId;
            const v2Tags = (app.v2Tags || [])
              .map(function (t) {
                return '<span class="tag-pill v2-tag">✦ ' + escapeHtml(t) + "</span>";
              })
              .join("");
            const baseTags = (app.tags || [])
              .map(function (t) {
                return '<span class="tag-pill">' + escapeHtml(t) + "</span>";
              })
              .join("");
            const passLinkHtml = app.passUrl
              ? '<a class="btn-ext" href="' +
                escapeHtml(app.passUrl) +
                '" target="_blank" rel="noopener" data-stop-prop="1">' +
                escapeHtml(app.passLabel || "核对页") +
                "</a>"
              : "";

            return (
              '<article class="app-card ' +
              (isSelected ? "selected" : "") +
              '" data-app-id="' +
              escapeHtml(app.id) +
              '" style="--card-accent: ' +
              escapeHtml(app.accent || "#2b6a4a") +
              '">' +
              '<div class="card-v2-ribbon">' +
              '<span class="card-num">NO.' +
              escapeHtml(app.number) +
              " · " +
              escapeHtml(app.id) +
              "</span>" +
              '<span class="v2-badge-pill">' +
              escapeHtml(app.v2Badge || "v2.0 精修正式版") +
              "</span>" +
              "</div>" +
              '<div class="card-top">' +
              '<div class="card-icon">' +
              escapeHtml(app.icon) +
              "</div>" +
              '<div class="card-titles">' +
              "<h3>" +
              escapeHtml(app.name) +
              "</h3>" +
              "<p>" +
              escapeHtml(app.subtitle) +
              "</p>" +
              "</div>" +
              "</div>" +
              '<div class="v2-feature-banner">' +
              "<strong>v2.0 升级:</strong>" +
              "<span>" +
              escapeHtml(app.v2Highlight || "") +
              "</span>" +
              "</div>" +
              '<div class="card-meta">' +
              '<div class="meta-row">' +
              '<span class="meta-key">对标:</span>' +
              '<span class="meta-val">' +
              escapeHtml(app.benchmark) +
              "</span>" +
              "</div>" +
              '<div class="meta-row">' +
              '<span class="meta-key">变现:</span>' +
              '<span class="meta-val">' +
              escapeHtml(app.monetization) +
              "</span>" +
              "</div>" +
              "</div>" +
              '<div class="tag-list">' +
              v2Tags +
              baseTags +
              "</div>" +
              '<div class="card-actions">' +
              '<button class="btn-sim" type="button" data-select="' +
              escapeHtml(app.id) +
              '">' +
              (isSelected ? "▶ 正在真机舱运行" : "在真机舱试玩") +
              "</button>" +
              passLinkHtml +
              '<a class="btn-ext" href="' +
              escapeHtml(app.path) +
              '" target="_blank" rel="noopener" data-stop-prop="1">↗ 全屏</a>' +
              "</div>" +
              "</article>"
            );
          })
          .join("");

        return (
          '<section class="track-section">' +
          '<div class="track-header">' +
          '<span class="track-badge">' +
          escapeHtml(track.badge) +
          "</span>" +
          "<h2>" +
          escapeHtml(track.title) +
          "</h2>" +
          "<p>" +
          escapeHtml(track.description) +
          "</p>" +
          "</div>" +
          '<div class="apps-grid">' +
          cards +
          "</div>" +
          "</section>"
        );
      })
      .join("");

    container.innerHTML =
      html ||
      '<div style="padding:40px;text-align:center;color:#94a3b8;">没有匹配到对应应用，请尝试清空搜索词。</div>';

    container.querySelectorAll("[data-stop-prop]").forEach(function (a) {
      a.addEventListener("click", function (ev) {
        ev.stopPropagation();
      });
    });

    container.querySelectorAll(".app-card").forEach(function (el) {
      el.addEventListener("click", function () {
        selectApp(el.dataset.appId, true);
      });
    });
  }

  // ==================== 视角二：老板漏斗 BI 与 9进2 赛马大盘渲染 ====================
  function formatRelativeOrClock(unixSec) {
    if (!unixSec) return "刚刚";
    const d = new Date(unixSec * 1000);
    const hh = String(d.getHours()).padStart(2, "0");
    const mm = String(d.getMinutes()).padStart(2, "0");
    const ss = String(d.getSeconds()).padStart(2, "0");
    return hh + ":" + mm + ":" + ss;
  }

  function renderBiView() {
    const data = state.biData || computeOfflineDashboard();
    const rows = Array.isArray(data.apps) ? data.apps.slice() : [];
    if (!rows.length) return;

    // 1. 全局工厂 KPI 汇总
    let totalInstalls = 0;
    let sumOnbRate = 0;
    let sumAhaRate = 0;
    let voodooPassCount = 0;
    let totalPaid = 0;
    let totalAds = 0;

    rows.forEach(function (r) {
      totalInstalls += Number(r.installs || 0);
      sumOnbRate += Number(r.onboarding_rate || 0);
      sumAhaRate += Number(r.aha_rate || 0);
      if (Number(r.d7_ret || 0) >= 15.0) voodooPassCount += 1;
      totalPaid += Number(r.conversions_a || 0) + Number(r.conversions_b || 0);
      totalAds += Number(r.ad_watches || 0);
    });

    const avgOnb = (sumOnbRate / rows.length).toFixed(1);
    const avgAha = (sumAhaRate / rows.length).toFixed(1);

    const kpiEl = document.getElementById("bi-kpi-strip");
    if (kpiEl) {
      kpiEl.innerHTML =
        '<div class="bi-kpi-card">' +
        '<div class="bi-kpi-label">全矩阵累计买量/自然激活</div>' +
        '<div class="bi-kpi-val">' +
        totalInstalls.toLocaleString() +
        "</div>" +
        '<div class="bi-kpi-sub">9 款单品统一归因池实时汇总</div>' +
        "</div>" +
        '<div class="bi-kpi-card">' +
        '<div class="bi-kpi-label">平均 Onboarding → Aha 穿透</div>' +
        '<div class="bi-kpi-val">' +
        avgOnb +
        "% → " +
        avgAha +
        "%</div>" +
        '<div class="bi-kpi-sub">首屏痛点诊断问卷显著抬升激活率</div>' +
        "</div>" +
        '<div class="bi-kpi-card">' +
        '<div class="bi-kpi-label">跨过 Voodoo D7 15% 生死线</div>' +
        '<div class="bi-kpi-val">' +
        voodooPassCount +
        " / " +
        rows.length +
        " 款</div>" +
        '<div class="bi-kpi-sub">D7 ≥ 15% 具备大规模商业买量正 ROI</div>' +
        "</div>" +
        '<div class="bi-kpi-card">' +
        '<div class="bi-kpi-label">付费成交单数 / 激励视频播放</div>' +
        '<div class="bi-kpi-val">' +
        totalPaid.toLocaleString() +
        " 单 / " +
        totalAds.toLocaleString() +
        " 次</div>" +
        '<div class="bi-kpi-sub">IAP 订阅买断 + IAA 流量主双轮驱动</div>' +
        "</div>";
    }

    // 2. Top 2 赛马冠军加冕卡
    const byScore = rows.slice().sort(function (a, b) {
      if (b.horse_score !== a.horse_score) return b.horse_score - a.horse_score;
      return b.d7_ret - a.d7_ret;
    });
    const champIds =
      Array.isArray(data.champions) && data.champions.length >= 2
        ? data.champions.slice(0, 2)
        : byScore.slice(0, 2).map(function (x) {
            return x.app_id;
          });

    const champs = champIds
      .map(function (cid) {
        return (
          rows.find(function (r) {
            return r.app_id === cid;
          }) || byScore[0]
        );
      })
      .filter(Boolean);

    const champEl = document.getElementById("bi-champions-grid");
    if (champEl) {
      champEl.innerHTML = champs
        .map(function (c, idx) {
          const meta = getAppMeta(c.app_id);
          const d7Diff = (Number(c.d7_ret) - 15.0).toFixed(1);
          const fillPct = Math.min(100, Math.round((Number(c.d7_ret) / 50) * 100));
          const rankLabel =
            idx === 0
              ? "TOP 1 赛马总冠军 · 建议倾斜 55% 买量预算"
              : "TOP 2 黄金扩量王 · 建议倾斜 35% 买量预算";

          return (
            '<article class="champ-card">' +
            '<div class="champ-top">' +
            '<div class="champ-identity">' +
            '<div class="champ-icon">' +
            escapeHtml(meta.icon) +
            "</div>" +
            "<div>" +
            '<div class="champ-rank-tag">' +
            rankLabel +
            "</div>" +
            "<h4>" +
            escapeHtml(meta.number + ". " + meta.name) +
            "</h4>" +
            "</div>" +
            "</div>" +
            '<div class="champ-score-box">' +
            '<div class="champ-score-num">' +
            escapeHtml(c.horse_score) +
            "</div>" +
            '<div class="champ-score-lbl">HORSE SCORE</div>' +
            "</div>" +
            "</div>" +
            '<div class="voodoo-bar-box">' +
            '<div class="voodoo-bar-head">' +
            "<span>次留 D1: <strong>" +
            escapeHtml(c.d1_ret) +
            "%</strong> · 七留 D7: <strong>" +
            escapeHtml(c.d7_ret) +
            "%</strong></span>" +
            '<span class="voodoo-pass-tag">超 Voodoo 15% 生死线 +' +
            d7Diff +
            "%</span>" +
            "</div>" +
            '<div class="voodoo-track">' +
            '<div class="voodoo-fill" style="width:' +
            fillPct +
            '%"></div>' +
            '<span class="voodoo-line" title="Voodoo D7 15% 投流生死线"></span>' +
            "</div>" +
            '<div class="voodoo-line-caption">' +
            "<span>0%</span>" +
            '<span style="color:#fda4af;">▲ Voodoo D7 15% 生死线</span>' +
            "<span>Aha 达成率 " +
            escapeHtml(c.aha_rate) +
            "%</span>" +
            "</div>" +
            "</div>" +
            '<div class="champ-verdict-row">' +
            '<span class="champ-winner-pill">' +
            escapeHtml(c.winner_summary) +
            "</span>" +
            '<button class="champ-sim-btn" type="button" data-bi-sim="' +
            escapeHtml(c.app_id) +
            '">真机实测</button>' +
            "</div>" +
            "</article>"
          );
        })
        .join("");

      champEl.querySelectorAll("[data-bi-sim]").forEach(function (btn) {
        btn.addEventListener("click", function () {
          selectApp(btn.dataset.biSim, true);
          showToast("已在右侧真机舱切换至冠军单品：" + getAppMeta(btn.dataset.biSim).name);
        });
      });
    }

    // 3. 全矩阵 9 款漏斗横向对比表
    const sortedRows = rows.slice().sort(function (a, b) {
      if (state.biSort === "installs") return b.installs - a.installs;
      if (state.biSort === "id") return String(a.app_id).localeCompare(String(b.app_id));
      if (b.horse_score !== a.horse_score) return b.horse_score - a.horse_score;
      return b.d7_ret - a.d7_ret;
    });

    const tableWrap = document.getElementById("bi-funnel-table-wrap");
    if (tableWrap) {
      const trs = sortedRows
        .map(function (r) {
          const meta = getAppMeta(r.app_id);
          const isChamp = champIds.indexOf(r.app_id) !== -1;
          const isGame = r.ad_watches > 0 && r.paywall_views === 0;
          const d7Ok = Number(r.d7_ret) >= 15.0;

          let monetHtml = "";
          if (isGame) {
            monetHtml =
              '<div class="ab-battle-box">' +
              '<div class="iaa-pill">人均激励视频 ' +
              escapeHtml(r.ad_per_user) +
              " 次/人 (总 " +
              Number(r.ad_watches).toLocaleString() +
              " 次)</div>" +
              '<span class="winner-caption">' +
              escapeHtml(r.winner_summary) +
              "</span>" +
              "</div>";
          } else {
            const aWin = Number(r.conv_a_rate) >= Number(r.conv_b_rate);
            monetHtml =
              '<div class="ab-battle-box">' +
              '<div class="ab-bars">' +
              '<span class="ab-pill ' +
              (aWin ? "win-a" : "") +
              '">A年卡: ' +
              escapeHtml(r.conv_a_rate) +
              "%</span>" +
              '<span class="ab-pill ' +
              (!aWin ? "win-b" : "") +
              '">B买断: ' +
              escapeHtml(r.conv_b_rate) +
              "%</span>" +
              "</div>" +
              '<span class="winner-caption">' +
              escapeHtml(r.winner_summary) +
              "</span>" +
              "</div>";
          }

          return (
            '<tr class="' +
            (isChamp ? "is-champ" : "") +
            '">' +
            "<td>" +
            '<div class="f-app-cell">' +
            '<span class="f-app-icon">' +
            escapeHtml(meta.icon) +
            "</span>" +
            "<div>" +
            '<div class="f-app-title">' +
            escapeHtml(meta.number + " " + meta.name) +
            (isChamp ? '<span class="crown-mini">晋级投流</span>' : "") +
            "</div>" +
            '<div style="font-size:11px;color:#64748b;">' +
            escapeHtml(r.app_id) +
            "</div>" +
            "</div>" +
            "</div>" +
            "</td>" +
            "<td>" +
            '<span class="f-score-pill ' +
            (isChamp ? "top" : "") +
            '">' +
            escapeHtml(r.horse_score) +
            "</span>" +
            "</td>" +
            "<td><strong>" +
            Number(r.installs).toLocaleString() +
            "</strong></td>" +
            '<td class="stage-bar-cell">' +
            '<div class="stage-bar-top"><strong>' +
            escapeHtml(r.onboarding_rate) +
            "%</strong><span>" +
            Number(r.onboarding_done).toLocaleString() +
            "</span></div>" +
            '<div class="stage-progress"><i style="width:' +
            Math.min(100, Number(r.onboarding_rate)) +
            '%"></i></div>' +
            "</td>" +
            '<td class="stage-bar-cell">' +
            '<div class="stage-bar-top"><strong>' +
            escapeHtml(r.aha_rate) +
            "%</strong><span>" +
            Number(r.aha_reached).toLocaleString() +
            "</span></div>" +
            '<div class="stage-progress aha"><i style="width:' +
            Math.min(100, Number(r.aha_rate)) +
            '%"></i></div>' +
            "</td>" +
            "<td>" +
            '<div style="font-size:11.5px;margin-bottom:3px;">D1: <strong>' +
            escapeHtml(r.d1_ret) +
            "%</strong></div>" +
            '<span class="ret-badge ' +
            (d7Ok ? "pass" : "warn") +
            '">D7: ' +
            escapeHtml(r.d7_ret) +
            "% " +
            (d7Ok ? "✓达标" : "低于15%") +
            "</span>" +
            "</td>" +
            "<td>" +
            monetHtml +
            "</td>" +
            "<td>" +
            '<button class="table-sim-btn" type="button" data-row-sim="' +
            escapeHtml(r.app_id) +
            '">试玩埋点</button>' +
            "</td>" +
            "</tr>"
          );
        })
        .join("");

      tableWrap.innerHTML =
        '<table class="funnel-table">' +
        "<thead><tr>" +
        "<th>产品矩阵单品</th>" +
        "<th>赛马分</th>" +
        "<th>安装激活</th>" +
        "<th>Onboarding 问卷完成率</th>" +
        "<th>核心 Aha 达成率</th>" +
        "<th>D1 / D7 留存生死线</th>" +
        "<th>A/B 付费墙胜出方 / 人均激励视频</th>" +
        "<th>右侧联动</th>" +
        "</tr></thead>" +
        "<tbody>" +
        trs +
        "</tbody>" +
        "</table>";

      tableWrap.querySelectorAll("[data-row-sim]").forEach(function (btn) {
        btn.addEventListener("click", function () {
          selectApp(btn.dataset.rowSim, true);
          showToast("右侧模拟器已加载 " + getAppMeta(btn.dataset.rowSim).name + "，交互埋点将实时滚动！");
        });
      });
    }

    // 4. 实时埋点事件流监控台
    const streamEl = document.getElementById("bi-event-stream");
    const streamMeta = document.getElementById("bi-stream-meta");
    const events = Array.isArray(data.recent_events) ? data.recent_events : [];
    if (streamMeta) {
      streamMeta.textContent = "实时展示最新 " + events.length + " 条埋点流水";
    }
    if (streamEl) {
      if (!events.length) {
        streamEl.innerHTML =
          '<div style="padding:22px;text-align:center;color:#64748b;">暂无实时埋点记录 — 在右侧 iPhone 真机舱点击任意功能或点击上方「模拟买量投放压测」即刻触发！</div>';
      } else {
        streamEl.innerHTML = events
          .map(function (ev) {
            const meta = getAppMeta(ev.app_id);
            const evName = ev.event_name || ev.event || "app_open";
            const label = EVENT_LABELS[evName] || evName;
            let metaShort = "";
            if (ev.meta_json && ev.meta_json !== "{}") {
              metaShort = String(ev.meta_json).slice(0, 66);
            }
            return (
              '<div class="event-row ev-' +
              escapeHtml(evName) +
              '">' +
              '<span class="ev-time">[' +
              escapeHtml(formatRelativeOrClock(ev.created_at)) +
              "]</span>" +
              '<span class="ev-app">' +
              escapeHtml(meta.icon + " " + meta.name) +
              "</span>" +
              '<span class="ev-tag ' +
              escapeHtml(evName) +
              '">' +
              escapeHtml(label) +
              "</span>" +
              '<span class="ev-variant">实验组:' +
              escapeHtml(ev.variant || "A") +
              "</span>" +
              (metaShort ? '<span class="ev-meta">' + escapeHtml(metaShort) + "</span>" : "") +
              "</div>"
            );
          })
          .join("");
      }
    }
  }

  // ⚡ 模拟一波买量投放压测 (+50 激活)：真实调用 POST /api/v1/telemetry/event 演示数据实时跳动
  async function runUaStressBurst() {
    if (state.burstRunning) return;
    state.burstRunning = true;
    const btn = document.getElementById("btn-bi-burst");
    const origText = btn ? btn.textContent : "";
    if (btn) {
      btn.disabled = true;
      btn.textContent = "正在注入 +50 买量激活漏斗 (0/50)...";
    }

    const appIds = state.manifest.apps.map(function (a) {
      return a.id;
    });
    const gameSet = { "04-luban-screw": true, "05-goose-market": true, "06-desk-backpack": true };
    const queue = [];

    // 构造精确 50 个新增安装激活及真实漏斗下游转化事件队列
    for (let i = 0; i < 50; i++) {
      const appId = appIds[i % appIds.length];
      const variant = i % 2 === 0 ? "B" : "A";
      const isGame = Boolean(gameSet[appId]);
      queue.push({ appId: appId, event: "app_open", variant: variant, meta: { src: "UA_Burst_TikTok", batch: i + 1 } });

      if (Math.random() < 0.86) {
        queue.push({ appId: appId, event: "onboarding_complete", variant: variant, meta: { src: "UA_Burst" } });
        if (Math.random() < 0.88) {
          queue.push({ appId: appId, event: "aha_moment", variant: variant, meta: { src: "UA_Burst" } });
          if (isGame) {
            const adCount = Math.random() < 0.65 ? 2 : 1;
            for (let k = 0; k < adCount; k++) {
              queue.push({ appId: appId, event: "ad_watched", variant: variant, meta: { slot: "rewarded_video" } });
            }
          } else if (Math.random() < 0.68) {
            queue.push({ appId: appId, event: "paywall_view", variant: variant, meta: { src: "UA_Burst" } });
            const convProb = variant === "B" ? 0.21 : 0.16;
            if (Math.random() < convProb) {
              queue.push({ appId: appId, event: "purchase_converted", variant: variant, meta: { src: "UA_Burst" } });
            }
          }
        }
      }
    }

    let activationsSent = 0;
    let cursor = 0;
    const workerCount = 4; // 4 并发复用 Keep-Alive，兼顾毫秒级吞吐与零阻塞

    async function worker() {
      while (cursor < queue.length) {
        const idx = cursor++;
        const item = queue[idx];
        await sendTelemetryEvent(item.appId, item.event, item.variant, item.meta);
        if (item.event === "app_open") {
          activationsSent += 1;
          if (btn && activationsSent % 10 === 0) {
            btn.textContent = "正在注入 +50 买量激活漏斗 (" + activationsSent + "/50)...";
          }
        }
      }
    }

    const workers = [];
    for (let w = 0; w < workerCount; w++) {
      workers.push(worker());
    }
    await Promise.all(workers);
    await fetchBiDashboard(false);

    if (btn) {
      btn.disabled = false;
      btn.textContent = origText;
    }
    state.burstRunning = false;
    showToast("买量压测完成，已上报 +50 激活与全链路转化事件");
  }

  // ==================== 顶层视角切换 & 右侧模拟器控制 ====================
  function switchPerspective(viewName) {
    const valid = ["studio", "bi", "delivery"];
    const target = valid.indexOf(viewName) !== -1 ? viewName : "studio";
    state.activeView = target;

    document.querySelectorAll(".persp-tab").forEach(function (btn) {
      btn.classList.toggle("active", btn.dataset.view === target);
    });

    ["studio", "bi", "delivery"].forEach(function (v) {
      const el = document.getElementById("view-" + v);
      if (el) {
        if (v === target) {
          el.removeAttribute("hidden");
          el.classList.add("active");
        } else {
          el.setAttribute("hidden", "hidden");
          el.classList.remove("active");
        }
      }
    });

    if (target === "bi") {
      fetchBiDashboard(false);
      startBiAutoPoll();
    } else {
      stopBiAutoPoll();
    }
  }

  function startBiAutoPoll() {
    stopBiAutoPoll();
    state.pollTimer = setInterval(function () {
      if (state.activeView === "bi" && !state.burstRunning) {
        fetchBiDashboard(false);
      }
    }, 3500);
  }

  function stopBiAutoPoll() {
    if (state.pollTimer) {
      clearInterval(state.pollTimer);
      state.pollTimer = null;
    }
  }

  function selectApp(appId, openMobileDrawer) {
    const app = state.manifest.apps.find(function (a) {
      return a.id === appId;
    });
    if (!app) return;
    state.selectedAppId = app.id;

    document.getElementById("sim-app-icon").textContent = app.icon;
    document.getElementById("sim-app-name").textContent = app.number + ". " + app.name;
    document.getElementById("sim-app-sub").textContent = app.subtitle;
    document.getElementById("sim-v2-pill").textContent = app.v2Badge || "v2.0 真机舱";
    document.getElementById("btn-open-new").href = app.path;

    document.getElementById("strat-benchmark").textContent = app.benchmark;
    document.getElementById("strat-monetization").textContent = app.monetization;
    document.getElementById("strat-channel").textContent = app.channel;
    document.getElementById("strat-v2-upgrade").textContent = app.v2Highlight || "v2.0 核心升级亮点";
    document.getElementById("strat-hook").textContent = app.hook;

    const iframe = document.getElementById("sim-iframe");
    if (iframe.dataset.currentSrc !== app.path) {
      iframe.src = app.path;
      iframe.dataset.currentSrc = app.path;
    }

    if (window.location.hash !== "#" + app.id) {
      history.replaceState(null, "", "#" + app.id);
    }

    if (openMobileDrawer && window.innerWidth <= 1120) {
      document.getElementById("simulator-pane").classList.add("open");
      document.getElementById("mobile-sim-fab").textContent = "✕ 返回总控工作台";
    }

    renderCatalog();

    // 若老板正处于 BI 视角切换真机应用，延迟 700ms 拉取一次子应用触发的 app_open 埋点
    if (state.activeView === "bi") {
      setTimeout(function () {
        fetchBiDashboard(false);
      }, 700);
    }
  }

  function previewPassInSimulator(url, title) {
    const iframe = document.getElementById("sim-iframe");
    iframe.src = url;
    iframe.dataset.currentSrc = url;
    document.getElementById("sim-app-icon").textContent = "云";
    document.getElementById("sim-app-name").textContent = title || "免安装云端实时协同页";
    document.getElementById("sim-app-sub").textContent = "每 5 秒自动轮询 /api/v1/rooms · 零安装跨端协同";
    document.getElementById("sim-v2-pill").textContent = "H5 免装云看板";
    document.getElementById("btn-open-new").href = url;

    if (window.innerWidth <= 1120) {
      document.getElementById("simulator-pane").classList.add("open");
      document.getElementById("mobile-sim-fab").textContent = "✕ 返回总控工作台";
    }
    showToast("已在右侧 iPhone 模拟器加载免安装云看板：" + url);
  }

  function bindEvents() {
    // 顶层三视角切换
    document.querySelectorAll(".persp-tab").forEach(function (btn) {
      btn.addEventListener("click", function () {
        switchPerspective(btn.dataset.view);
      });
    });

    // 赛道筛选
    document.querySelectorAll(".tab-btn").forEach(function (btn) {
      btn.addEventListener("click", function () {
        document.querySelectorAll(".tab-btn").forEach(function (b) {
          b.classList.remove("active");
        });
        btn.classList.add("active");
        state.activeTrack = btn.dataset.track;
        renderCatalog();
      });
    });

    // 搜索框
    const searchEl = document.getElementById("search-input");
    if (searchEl) {
      searchEl.addEventListener("input", function (e) {
        state.query = e.target.value;
        renderCatalog();
      });
    }

    // BI 按钮与排序
    const btnRefresh = document.getElementById("btn-bi-refresh");
    if (btnRefresh) {
      btnRefresh.addEventListener("click", function () {
        fetchBiDashboard(true);
      });
    }

    const btnBurst = document.getElementById("btn-bi-burst");
    if (btnBurst) {
      btnBurst.addEventListener("click", function () {
        runUaStressBurst();
      });
    }

    const btnProbe = document.getElementById("btn-probe-event");
    if (btnProbe) {
      btnProbe.addEventListener("click", async function () {
        const appId = state.selectedAppId || "01-diet-scanner";
        await sendTelemetryEvent(appId, "aha_moment", "B", {
          source: "simulator_live_probe",
          ts: Date.now()
        });
        await fetchBiDashboard(false);
        showToast("已为「" + getAppMeta(appId).name + "」上报 aha_moment 实时埋点！");
      });
    }

    document.querySelectorAll(".sort-chip").forEach(function (chip) {
      chip.addEventListener("click", function () {
        document.querySelectorAll(".sort-chip").forEach(function (c) {
          c.classList.remove("active");
        });
        chip.classList.add("active");
        state.biSort = chip.dataset.sort;
        renderBiView();
      });
    });

    // 交付仓复制按钮
    document.querySelectorAll("[data-copy-text]").forEach(function (btn) {
      btn.addEventListener("click", async function () {
        const text = btn.getAttribute("data-copy-text") || "";
        const ok = await copyTextSafe(text);
        if (ok) {
          const orig = btn.textContent;
          btn.textContent = "已复制";
          setTimeout(function () {
            btn.textContent = orig;
          }, 1400);
          showToast("已复制到剪贴板：" + text);
        }
      });
    });

    const btnCopyWxAd = document.getElementById("btn-copy-wx-ad");
    if (btnCopyWxAd) {
      btnCopyWxAd.addEventListener("click", async function () {
        const code = document.getElementById("wx-ad-snippet").textContent;
        const ok = await copyTextSafe(code);
        if (ok) {
          showToast("已复制微信激励视频流量主接入代码段");
        }
      });
    }

    document.querySelectorAll("[data-preview-app]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        selectApp(btn.getAttribute("data-preview-app"), true);
        showToast("已联动右侧 iPhone 模拟器试玩");
      });
    });

    document.querySelectorAll("[data-preview-pass]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        previewPassInSimulator(
          btn.getAttribute("data-preview-pass"),
          btn.getAttribute("data-pass-title")
        );
      });
    });

    const customRoomForm = document.getElementById("custom-room-form");
    if (customRoomForm) {
      customRoomForm.addEventListener("submit", function (e) {
        e.preventDefault();
        const input = document.getElementById("custom-room-input");
        const code = (input.value || "").trim().toUpperCase() || "DEMO88";
        const targetUrl = "./pass.html?code=" + encodeURIComponent(code);
        window.open(targetUrl, "_blank", "noopener");
      });
    }

    // 右侧真机模拟器控制栏
    document.getElementById("btn-reload").addEventListener("click", function () {
      const iframe = document.getElementById("sim-iframe");
      try {
        if (iframe.contentWindow) {
          iframe.contentWindow.location.reload();
          return;
        }
      } catch (_) {}
      iframe.src = iframe.dataset.currentSrc || iframe.src;
    });

    document.getElementById("btn-prev").addEventListener("click", function () {
      const apps = state.manifest.apps;
      const idx = apps.findIndex(function (a) {
        return a.id === state.selectedAppId;
      });
      const prev = apps[(idx - 1 + apps.length) % apps.length];
      selectApp(prev.id, false);
    });

    document.getElementById("btn-next").addEventListener("click", function () {
      const apps = state.manifest.apps;
      const idx = apps.findIndex(function (a) {
        return a.id === state.selectedAppId;
      });
      const next = apps[(idx + 1) % apps.length];
      selectApp(next.id, false);
    });

    document.getElementById("btn-viewport").addEventListener("click", function (e) {
      state.wideMode = !state.wideMode;
      document.getElementById("phone-bezel").classList.toggle("wide-mode", state.wideMode);
      e.currentTarget.textContent = state.wideMode ? "宽屏" : "标准";
    });

    document.getElementById("btn-strategy").addEventListener("click", function () {
      document.getElementById("strategy-drawer").classList.toggle("collapsed");
    });

    document.getElementById("strat-hook").addEventListener("click", async function (e) {
      const btn = e.currentTarget;
      const text = btn.textContent;
      const ok = await copyTextSafe(text);
      if (ok) {
        const orig = text;
        btn.textContent = "已复制爆款文案钩子";
        setTimeout(function () {
          btn.textContent = orig;
        }, 1400);
      }
    });

    const fab = document.getElementById("mobile-sim-fab");
    fab.addEventListener("click", function () {
      const pane = document.getElementById("simulator-pane");
      const isOpen = pane.classList.toggle("open");
      fab.textContent = isOpen ? "✕ 返回总控工作台" : "查看预览舱";
    });

    // 监听子应用 postMessage 实时埋点桥（兼容离线与在线真机联动）
    window.addEventListener("message", function (ev) {
      if (ev.origin && ev.origin !== "null" && window.location.origin !== "null" && ev.origin !== window.location.origin) {
        return;
      }
      const d = ev && ev.data;
      if (!d || typeof d !== "object") return;
      if (d.type === "matrix_sdk_event" || d.type === "telemetry" || d.type === "matrix_telemetry" || d.telemetryEvent) {
        const appId = d.app_id || d.appId || state.selectedAppId;
        const evName = d.event_name || d.event || d.telemetryEvent;
        if (appId && evName) {
          if (!state.cloudOnline) {
            recordOfflineEvent(appId, evName, d.variant || "A", d.meta || {});
          }
          if (state.activeView === "bi") {
            fetchBiDashboard(false);
          }
        }
      }
    });
  }

  (async function init() {
    await loadManifest();
    bindEvents();

    const hashRaw = window.location.hash.replace("#", "").trim();
    const matchedApp = state.manifest.apps.find(function (a) {
      return a.id === hashRaw;
    });
    const initialApp = matchedApp || state.manifest.apps[0];
    selectApp(initialApp.id, false);

    // 探测云端底座在线状态并预热 BI 缓存
    fetchBiDashboard(false);

    if (hashRaw === "bi" || hashRaw === "delivery") {
      switchPerspective(hashRaw);
    }
  })();
})();
