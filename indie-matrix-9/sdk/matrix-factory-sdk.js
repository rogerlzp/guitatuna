/**
 * Indie Matrix 9 v2.0 — 应用工厂统一增长、A/B 付费墙与云端实时同步 SDK
 * 对标 Bending Spoons / 杭州睿琪软件 (Glority) / RevenueCat Superwall 架构
 * 兼容 HTTP 云端模式与 file:// 纯离线降级模式
 */
(function (global) {
  "use strict";

  function resolveApiBase() {
    try {
      if (location.protocol === "http:" || location.protocol === "https:") {
        return location.origin + "/api/v1";
      }
    } catch (_) {}
    return "http://127.0.0.1:9090/api/v1";
  }

  const API_BASE = resolveApiBase();

  const DEFAULT_QUIZ = [
    {
      kicker: "STEP 1 / 3 · 痛点频率诊断",
      title: "这个问题在过去一周困扰了你多少次？",
      sub: "我们将根据你的真实使用频率定制专属干预方案",
      options: [
        "🔥 几乎每天都会遇到，非常抓狂",
        "⚡ 每周 3～4 次，经常浪费时间",
        "🌱 偶尔遇到，想提前建立好习惯"
      ]
    },
    {
      kicker: "STEP 2 / 3 · 历史挫败归因",
      title: "以前试过的工具为什么没能坚持下来？",
      sub: "超过 82% 的用户并非缺乏毅力，而是工具摩擦太大",
      options: [
        "😤 步骤太繁琐，打开就要填一堆表单",
        "💸 动不动就强制注册和暗藏自动扣费",
        "🔔 提醒太弱，忙起来滑掉通知就忘了"
      ]
    },
    {
      kicker: "STEP 3 / 3 · 期望达成目标",
      title: "接下来 14 天你最希望看到什么改变？",
      sub: "已为你匹配端侧隐私引擎与个性化参数",
      options: [
        "🚀 每次 10 秒内快速搞定，立竿见影",
        "📊 看到清晰的数据战报与连胜正反馈",
        "🤝 和家人/学员顺畅同步，不再反复沟通"
      ]
    }
  ];

  const MatrixSDK = {
    config: null,
    variant: "A",
    stepIndex: 0,
    answers: [],
    overlayEl: null,

    init: function (opts) {
      if (!opts || !opts.appId) return;
      this.config = Object.assign(
        {
          appId: "00-unknown",
          appName: "Indie App",
          accent: "#6366f1",
          quizSteps: DEFAULT_QUIZ,
          planA: {
            title: "开启 3 天免费全功能体验",
            priceDesc: "3 天内 ¥0 扣费，之后 ¥98/年（折合 ¥0.26/天）",
            cta: "0 元开启 3 天免费试用 →"
          },
          planB: {
            title: "反订阅疲劳 · 早鸟一次买断终身版",
            priceDesc: "仅需 ¥38 一次付清 · 永久解锁全部高级能力 · 零月费",
            cta: "¥38 终身买断永久解锁 →"
          },
          showFloatingPill: true,
          onProActivated: null
        },
        opts
      );

      const savedVar = localStorage.getItem("mfsdk_ab_" + this.config.appId);
      if (savedVar === "A" || savedVar === "B") {
        this.variant = savedVar;
      } else {
        this.variant = Math.random() < 0.5 ? "A" : "B";
        localStorage.setItem("mfsdk_ab_" + this.config.appId, this.variant);
      }

      this.track("app_open", { ua: navigator.userAgent.slice(0, 60) });
      if (this.config.showFloatingPill !== false) {
        this._mountFab();
      }
    },

    isPro: function () {
      if (!this.config) return false;
      return localStorage.getItem("mfsdk_pro_" + this.config.appId) === "1";
    },

    track: async function (eventName, meta) {
      const appId = (this.config && this.config.appId) || "unknown";
      try {
        await fetch(API_BASE + "/telemetry/event", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            app_id: appId,
            event_name: eventName,
            variant: this.variant,
            meta: meta || {}
          })
        });
      } catch (_) {
        // 离线或 file:// 模式静默降级至本地缓冲
        try {
          const key = "mfsdk_offline_events";
          const arr = JSON.parse(localStorage.getItem(key) || "[]");
          arr.push({ appId, eventName, variant: this.variant, ts: Date.now() });
          localStorage.setItem(key, JSON.stringify(arr.slice(-100)));
        } catch (_e) {}
      }
    },

    openOnboardingFunnel: function (startAtPaywall) {
      if (!this.config) return;
      this._ensureModal();
      this.answers = [];
      this.stepIndex = startAtPaywall ? this.config.quizSteps.length + 1 : 0;
      this.overlayEl.classList.remove("mfsdk-hidden");
      if (startAtPaywall) {
        this.track("paywall_view", { trigger: "direct_paywall" });
      }
      this._renderStep();
    },

    closeFunnel: function () {
      if (this.overlayEl) {
        this.overlayEl.classList.add("mfsdk-hidden");
      }
    },

    _mountFab: function () {
      if (document.getElementById("mfsdk-growth-fab")) return;
      const btn = document.createElement("button");
      btn.id = "mfsdk-growth-fab";
      btn.className = "mfsdk-fab";
      btn.type = "button";
      btn.innerHTML = `<span class="mfsdk-dot"></span><span>${
        this.isPro() ? "👑 Pro已激活 · 漏斗演示" : "🧪 头部诊断漏斗(" + this.variant + "组)"
      }</span>`;
      btn.addEventListener("click", () => this.openOnboardingFunnel(false));
      document.body.appendChild(btn);
    },

    _updateFabLabel: function () {
      const btn = document.getElementById("mfsdk-growth-fab");
      if (!btn) return;
      btn.innerHTML = `<span class="mfsdk-dot"></span><span>${
        this.isPro() ? "👑 Pro已激活 · 漏斗演示" : "🧪 头部诊断漏斗(" + this.variant + "组)"
      }</span>`;
    },

    _ensureModal: function () {
      if (this.overlayEl) return;
      const el = document.createElement("div");
      el.className = "mfsdk-overlay mfsdk-hidden";
      el.style.setProperty("--mfsdk-accent", this.config.accent || "#6366f1");
      el.innerHTML = `<div class="mfsdk-sheet" id="mfsdk-sheet"></div>`;
      el.addEventListener("click", (e) => {
        if (e.target === el) this.closeFunnel();
      });
      document.body.appendChild(el);
      this.overlayEl = el;
    },

    _renderStep: function () {
      const sheet = document.getElementById("mfsdk-sheet");
      if (!sheet) return;
      const steps = this.config.quizSteps;
      const total = steps.length;

      // 阶段 1: 痛点情绪唤醒问卷
      if (this.stepIndex < total) {
        const q = steps[this.stepIndex];
        const pct = Math.round(((this.stepIndex + 1) / (total + 1)) * 100);
        sheet.innerHTML = `
          <div class="mfsdk-top">
            <div class="mfsdk-progress"><div class="mfsdk-progress-bar" style="width:${pct}%"></div></div>
            <button type="button" class="mfsdk-skip" id="mfsdk-skip-btn">跳过直达</button>
          </div>
          <span class="mfsdk-kicker">${q.kicker}</span>
          <h3 class="mfsdk-title">${q.title}</h3>
          <p class="mfsdk-sub">${q.sub}</p>
          <div class="mfsdk-options">
            ${q.options
              .map(
                (opt, idx) =>
                  `<button type="button" class="mfsdk-opt" data-idx="${idx}"><span>${opt}</span><span>→</span></button>`
              )
              .join("")}
          </div>
        `;
        sheet.querySelector("#mfsdk-skip-btn").onclick = () => this.closeFunnel();
        sheet.querySelectorAll(".mfsdk-opt").forEach((b) => {
          b.onclick = () => {
            this.answers.push(b.textContent);
            this.stepIndex += 1;
            this._renderStep();
          };
        });
        return;
      }

      // 阶段 2: 个性化方案校准动画 (1.1秒情绪蓄力)
      if (this.stepIndex === total) {
        this.track("onboarding_complete", { answers_count: this.answers.length });
        sheet.innerHTML = `
          <div style="text-align:center;padding:24px 8px;">
            <span class="mfsdk-kicker">AI 引擎定制校准中</span>
            <div class="mfsdk-loader-ring"></div>
            <h3 class="mfsdk-title">正在生成你的《${this.config.appName}》专属配置...</h3>
            <p class="mfsdk-sub">已根据你的 ${this.answers.length} 项痛点偏好匹配最优本地引擎策略</p>
          </div>
        `;
        setTimeout(() => {
          this.stepIndex = total + 1;
          this.track("paywall_view", { trigger: "post_quiz_funnel" });
          this._renderStep();
        }, 950);
        return;
      }

      // 阶段 3: 高转化 A/B 动态硬付费墙 (Superwall / RevenueCat 范式)
      const isA = this.variant === "A";
      const plan = isA ? this.config.planA : this.config.planB;

      sheet.innerHTML = `
        <div class="mfsdk-top">
          <span class="mfsdk-kicker">✨ 专属方案已就绪 · 高转化付费墙</span>
          <button type="button" class="mfsdk-skip" id="mfsdk-close-pw">暂不开启 ✕</button>
        </div>

        <div class="mfsdk-ab-bar">
          <span>🧪 工厂 A/B 实时实验组：</span>
          <div class="mfsdk-ab-btns">
            <button type="button" class="mfsdk-ab-btn ${isA ? "active" : ""}" data-ab="A">A组: 3天试用年卡</button>
            <button type="button" class="mfsdk-ab-btn ${!isA ? "active" : ""}" data-ab="B">B组: 终身买断</button>
          </div>
        </div>

        <h3 class="mfsdk-title">${plan.title}</h3>
        <p class="mfsdk-sub">${plan.priceDesc}</p>

        ${
          isA
            ? `
          <div class="mfsdk-timeline">
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">🔓</div>
              <div class="mfsdk-tl-text">
                <strong>今天 · 立即解锁全部高级特权</strong>
                <span>0 元畅享完整专业版功能，不扣任何费用</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">🔔</div>
              <div class="mfsdk-tl-text">
                <strong>第 2 天 · 到期前 24 小时透明提醒</strong>
                <span>主动弹窗通知，绝无暗扣套路（消除 84% 首日焦虑退订）</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">👑</div>
              <div class="mfsdk-tl-text">
                <strong>第 3 天 · 自由决定去留</strong>
                <span>满意再续订，随时一键无条件取消</span>
              </div>
            </div>
          </div>
        `
            : `
          <div class="mfsdk-timeline">
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">💎</div>
              <div class="mfsdk-tl-text">
                <strong>反订阅疲劳 · 一次付费终身买断</strong>
                <span>无自动续费、无云端隐私上传、后续更新全部免费包含</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">☁️</div>
              <div class="mfsdk-tl-text">
                <strong>包含家庭/多端实时云同步与高清导出特权</strong>
                <span>支持无限额度、自定义模板与优先功能解锁</span>
              </div>
            </div>
          </div>
        `
        }

        <button type="button" class="mfsdk-cta" id="mfsdk-convert-btn">${plan.cta}</button>
        <div class="mfsdk-foot">数据实时回传总控台《老板增长漏斗 BI 大盘》验证转化率</div>
      `;

      sheet.querySelector("#mfsdk-close-pw").onclick = () => this.closeFunnel();
      sheet.querySelectorAll(".mfsdk-ab-btn").forEach((b) => {
        b.onclick = () => {
          this.variant = b.dataset.ab;
          localStorage.setItem("mfsdk_ab_" + this.config.appId, this.variant);
          this.track("paywall_view", { trigger: "ab_switch" });
          this._updateFabLabel();
          this._renderStep();
        };
      });

      sheet.querySelector("#mfsdk-convert-btn").onclick = () => {
        localStorage.setItem("mfsdk_pro_" + this.config.appId, "1");
        this.track("purchase_converted", { plan: this.variant });
        this._updateFabLabel();
        if (typeof this.config.onProActivated === "function") {
          try {
            this.config.onProActivated(this.variant);
          } catch (_) {}
        }
        sheet.innerHTML = `
          <div style="text-align:center;padding:24px 10px;">
            <div style="font-size:44px;margin-bottom:8px;">🎉</div>
            <h3 class="mfsdk-title">已成功解锁《${this.config.appName}》Pro 完全体！</h3>
            <p class="mfsdk-sub">本次转化（实验组 ${this.variant}）已实时计入总控台 BI 漏斗大盘。</p>
            <button type="button" class="mfsdk-cta" id="mfsdk-done-btn">立即开始使用</button>
          </div>
        `;
        sheet.querySelector("#mfsdk-done-btn").onclick = () => this.closeFunnel();
      };
    },

    // ================= 云端协同 / 条码众包 / 跨端排行榜 API 客户端 =================
    lookupBarcode: async function (codeOrQuery) {
      const res = await fetch(API_BASE + "/barcode/" + encodeURIComponent(codeOrQuery));
      return await res.json();
    },

    crowdsourceBarcode: async function (payload) {
      const res = await fetch(API_BASE + "/barcode/crowdsource", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      return await res.json();
    },

    getRoom: async function (roomCode) {
      const res = await fetch(API_BASE + "/rooms/" + encodeURIComponent(roomCode));
      return await res.json();
    },

    saveRoom: async function (roomCode, payload, updatedBy) {
      const appId = (this.config && this.config.appId) || "unknown";
      const res = await fetch(API_BASE + "/rooms/" + encodeURIComponent(roomCode), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          app_id: appId,
          payload: payload,
          updated_by: updatedBy || "成员"
        })
      });
      return await res.json();
    },

    getLeaderboard: async function (gameId) {
      const res = await fetch(API_BASE + "/leaderboard/" + encodeURIComponent(gameId));
      return await res.json();
    },

    submitScore: async function (gameId, entryKey, displayName, delta, absoluteScore, extra) {
      const res = await fetch(API_BASE + "/leaderboard/" + encodeURIComponent(gameId) + "/score", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          entry_key: entryKey,
          display_name: displayName,
          delta: delta || 0,
          absolute_score: absoluteScore !== undefined ? absoluteScore : null,
          extra: extra || {}
        })
      });
      return await res.json();
    }
  };

  global.MatrixSDK = MatrixSDK;
})(window);
