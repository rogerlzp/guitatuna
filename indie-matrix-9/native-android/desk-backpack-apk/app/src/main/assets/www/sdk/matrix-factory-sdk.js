/**
 * Indie Matrix 9 v2.0 — 应用工厂统一增长、A/B 付费墙与云端实时同步 SDK
 * 对标 Bending Spoons / 杭州睿琪软件 (Glority) / RevenueCat Superwall 架构
 * 兼容 HTTP 云端模式与 file:// 纯离线降级模式
 */
(function (global) {
  "use strict";

  function resolveApiBase() {
    try {
      if (typeof global.MATRIX_API_BASE === "string" && global.MATRIX_API_BASE.trim()) {
        return global.MATRIX_API_BASE.trim().replace(/\/+$/, "");
      }
      const host = (location && location.hostname) || "";
      if ((location.protocol === "http:" || location.protocol === "https:") && !/^appassets\./i.test(host)) {
        return location.origin + "/api/v1";
      }
    } catch (_) {}
    return "http://127.0.0.1:9090/api/v1";
  }

  function resolveOpsHubBase() {
    try {
      if (typeof global.OPS_HUB_BASE === "string" && global.OPS_HUB_BASE.trim()) {
        return global.OPS_HUB_BASE.trim().replace(/\/+$/, "");
      }
    } catch (_) {}
    return "";
  }

  function readAttributionParams() {
    try {
      const q = new URLSearchParams(location.search || "");
      return {
        channel: q.get("channel") || "",
        creative_id: q.get("creative_id") || ""
      };
    } catch (_) {
      return { channel: "", creative_id: "" };
    }
  }

  const API_BASE = resolveApiBase();

  const DEFAULT_QUIZ = [
    {
      kicker: "第 1 / 3 步 · 使用频率",
      title: "这个问题在过去一周困扰了你多少次？",
      sub: "根据你的使用频率配置默认偏好",
      options: [
        "几乎每天都会遇到",
        "每周 3～4 次",
        "偶尔遇到，想提前养成习惯"
      ]
    },
    {
      kicker: "第 2 / 3 步 · 常见困扰",
      title: "之前用过的工具为什么没坚持下来？",
      sub: "减少操作步骤与打扰，才能用得长久",
      options: [
        "步骤繁琐，打开要填很多项",
        "强制注册或担心自动续费",
        "提醒不够清楚，滑掉就忘了"
      ]
    },
    {
      kicker: "第 3 / 3 步 · 目标偏好",
      title: "接下来 14 天最希望达成什么效果？",
      sub: "所有数据默认优先保存在本机",
      options: [
        "每次 10 秒内快速完成",
        "看到清晰的记录与统计",
        "和家人或学员顺畅同步"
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
          accent: "#C49A45",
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

      try {
        const openKey = "mfsdk_opened_" + this.config.appId;
        if (!sessionStorage.getItem(openKey)) {
          sessionStorage.setItem(openKey, "1");
          this.track("app_open", { ua: navigator.userAgent.slice(0, 60) });
        }
      } catch (_) {
        this.track("app_open", { ua: navigator.userAgent.slice(0, 60) });
      }
      this.flushOfflineEvents();
      if (typeof global.addEventListener === "function") {
        global.addEventListener("online", () => this.flushOfflineEvents());
      }
      if (this.config.showFloatingPill !== false) {
        this._mountFab();
      }
    },

    isPro: function () {
      if (!this.config) return false;
      return localStorage.getItem("mfsdk_pro_" + this.config.appId) === "1";
    },

    reportToOpsHub: async function (productId, eventName, props) {
      const hubBase = resolveOpsHubBase();
      if (!hubBase) return false;
      const attr = readAttributionParams();
      let sid = "";
      try {
        sid = sessionStorage.getItem("mfsdk_sid") || "";
        if (!sid) {
          sid = "sess_" + Math.random().toString(36).slice(2, 12);
          sessionStorage.setItem("mfsdk_sid", sid);
        }
      } catch (_) {
        sid = "sess_" + Date.now();
      }
      const ev = {
        event_id: "ev_" + Date.now() + "_" + Math.random().toString(36).slice(2, 8),
        event_name: eventName,
        ts: Date.now(),
        app: productId,
        product_id: productId,
        app_version: "2.0.0",
        platform: "web",
        os_version: navigator.platform || "web",
        device_model: navigator.userAgent.slice(0, 60),
        session_id: sid,
        channel_hint: attr.channel || "direct",
        creative_id: attr.creative_id || "",
        experiment_variant: this.variant,
        props: props || {}
      };
      try {
        await fetch(hubBase + "/events", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ batch: [ev] })
        });
        return true;
      } catch (_) {
        return false;
      }
    },

    _queueOfflineEvent: function (ev) {
      try {
        const key = "mfsdk_offline_events";
        const arr = JSON.parse(localStorage.getItem(key) || "[]");
        arr.push(ev);
        localStorage.setItem(key, JSON.stringify(arr.slice(-100)));
      } catch (_e) {}
    },

    flushOfflineEvents: async function () {
      if (this._flushingOffline) return 0;
      let arr = [];
      try {
        arr = JSON.parse(localStorage.getItem("mfsdk_offline_events") || "[]");
      } catch (_) {
        return 0;
      }
      if (!Array.isArray(arr) || arr.length === 0) return 0;
      this._flushingOffline = true;
      let flushed = 0;
      const remaining = [];
      try {
        for (let i = 0; i < arr.length; i++) {
          const item = arr[i];
          try {
            const res = await fetch(API_BASE + "/telemetry/event", {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                app_id: item.appId || "unknown",
                event_name: item.eventName || "app_open",
                variant: item.variant || "A",
                meta: item.meta || { replayed: true, queuedAt: item.ts }
              })
            });
            if (res && res.ok) {
              flushed++;
            } else {
              remaining.push(item);
            }
          } catch (_) {
            remaining.push(item);
            for (let j = i + 1; j < arr.length; j++) remaining.push(arr[j]);
            break;
          }
        }
        try {
          if (remaining.length === 0) {
            localStorage.removeItem("mfsdk_offline_events");
          } else {
            localStorage.setItem("mfsdk_offline_events", JSON.stringify(remaining.slice(-100)));
          }
        } catch (_e) {}
      } finally {
        this._flushingOffline = false;
      }
      return flushed;
    },

    track: async function (eventName, meta) {
      const appId = (this.config && this.config.appId) || "unknown";
      const mappedProduct = appId === "03-swipe-clean" ? "swipe_purge" : appId === "02-focus-brick" ? "brick_lock" : appId;
      this.reportToOpsHub(mappedProduct, eventName === "app_open" ? "app_launch" : eventName, meta || {});
      try {
        if (global.parent && global.parent !== global) {
          global.parent.postMessage(
            { type: "matrix_sdk_event", viaSdk: true, appId, eventName, variant: this.variant, meta: meta || {} },
            "*"
          );
        }
      } catch (_) {}
      try {
        const res = await fetch(API_BASE + "/telemetry/event", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            app_id: appId,
            event_name: eventName,
            variant: this.variant,
            meta: meta || {}
          })
        });
        if (!res || !res.ok) {
          this._queueOfflineEvent({ appId, eventName, variant: this.variant, meta: meta || {}, ts: Date.now() });
        }
      } catch (_) {
        this._queueOfflineEvent({ appId, eventName, variant: this.variant, meta: meta || {}, ts: Date.now() });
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
        this.isPro() ? "PRO 已开启" : "偏好定制"
      }</span>`;
      btn.addEventListener("click", () => this.openOnboardingFunnel(false));
      document.body.appendChild(btn);
    },

    _updateFabLabel: function () {
      const btn = document.getElementById("mfsdk-growth-fab");
      if (!btn) return;
      btn.innerHTML = `<span class="mfsdk-dot"></span><span>${
        this.isPro() ? "PRO 已开启" : "偏好定制"
      }</span>`;
    },

    _ensureModal: function () {
      if (this.overlayEl) return;
      const el = document.createElement("div");
      el.className = "mfsdk-overlay mfsdk-hidden";
      el.style.setProperty("--mfsdk-accent", this.config.accent || "#C49A45");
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
            <button type="button" class="mfsdk-skip" id="mfsdk-skip-btn">跳过</button>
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
            <span class="mfsdk-kicker">偏好配置中</span>
            <div class="mfsdk-loader-ring"></div>
            <h3 class="mfsdk-title">正在为你准备《${this.config.appName}》默认设置…</h3>
            <p class="mfsdk-sub">已根据你的 ${this.answers.length} 项选择调整本机配置</p>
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
          <span class="mfsdk-kicker">方案选择</span>
          <button type="button" class="mfsdk-skip" id="mfsdk-close-pw">暂不开启 ×</button>
        </div>

        <div class="mfsdk-ab-bar">
          <span>计费方式：</span>
          <div class="mfsdk-ab-btns">
            <button type="button" class="mfsdk-ab-btn ${isA ? "active" : ""}" data-ab="A">年卡（含 3 天免费体验）</button>
            <button type="button" class="mfsdk-ab-btn ${!isA ? "active" : ""}" data-ab="B">一次买断终身版</button>
          </div>
        </div>

        <h3 class="mfsdk-title">${plan.title}</h3>
        <p class="mfsdk-sub">${plan.priceDesc}</p>

        ${
          isA
            ? `
          <div class="mfsdk-timeline">
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">01</div>
              <div class="mfsdk-tl-text">
                <strong>今天 · 立即开启全部功能</strong>
                <span>0 元试用完整版，今日不产生扣费</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">02</div>
              <div class="mfsdk-tl-text">
                <strong>第 2 天 · 到期前 24 小时提醒</strong>
                <span>提前通知提醒，无隐蔽扣费</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">03</div>
              <div class="mfsdk-tl-text">
                <strong>第 3 天 · 自由决定去留</strong>
                <span>满意再续订，随时可在商店取消</span>
              </div>
            </div>
          </div>
        `
            : `
          <div class="mfsdk-timeline">
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">01</div>
              <div class="mfsdk-tl-text">
                <strong>一次付费，长期可用</strong>
                <span>无自动续费、数据优先存本机、后续更新免费包含</span>
              </div>
            </div>
            <div class="mfsdk-tl-row">
              <div class="mfsdk-tl-icon">02</div>
              <div class="mfsdk-tl-text">
                <strong>含多端同步与高清导出</strong>
                <span>不限使用次数，含模板与导出能力</span>
              </div>
            </div>
          </div>
        `
        }

        <button type="button" class="mfsdk-cta" id="mfsdk-convert-btn">${plan.cta}</button>
        <div class="mfsdk-foot">支持本地离线使用 · 随时可在设置中管理</div>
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
            <div style="display:inline-block;padding:4px 12px;border-radius:4px;background:rgba(45,106,79,0.25);color:#8FD0B0;font-size:12px;font-weight:800;margin-bottom:10px;">已开通</div>
            <h3 class="mfsdk-title">已开启《${this.config.appName}》完整版</h3>
            <p class="mfsdk-sub">当前方案：${this.variant === "B" ? "一次买断终身版" : "年卡体验版"}，全部功能已解锁。</p>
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

    saveRoom: async function (roomCode, payload, updatedBy, opts) {
      const appId = (this.config && this.config.appId) || "unknown";
      const cleanCode = String(roomCode || "").trim().toUpperCase();
      const options = opts && typeof opts === "object" ? opts : {};
      let storedToken = "";
      try {
        storedToken = localStorage.getItem("mfsdk_room_token_" + cleanCode) || "";
      } catch (_) {}
      const tokenToSend = options.writeToken || options.write_token || storedToken || "";
      const bodyObj = {
        app_id: appId,
        payload: payload,
        updated_by: updatedBy || "成员"
      };
      const expectedVer = options.expectedVersion !== undefined ? options.expectedVersion : options.expected_version;
      if (expectedVer !== undefined && expectedVer !== null) {
        bodyObj.expected_version = expectedVer;
      }
      if (tokenToSend) {
        bodyObj.write_token = tokenToSend;
      }
      const res = await fetch(API_BASE + "/rooms/" + encodeURIComponent(cleanCode), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(bodyObj)
      });
      const data = await res.json();
      if (data && data.status === undefined) {
        data.status = res.status;
      }
      if (data && data.ok && tokenToSend) {
        try {
          localStorage.setItem("mfsdk_room_token_" + cleanCode, tokenToSend);
        } catch (_) {}
      }
      return data;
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
})(typeof window !== "undefined" ? window : globalThis);
