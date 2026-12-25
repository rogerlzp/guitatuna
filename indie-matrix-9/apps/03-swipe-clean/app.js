/* ==========================================================================
   滑滑清相册 SwipePurge — 主控交互与商业化闭环引擎 (app.js)
   - 双源驱动：30张开箱即玩程序化相册 + 真机本地多图导入 (100% 端侧运行)
   - 丝滑物理卡片：Pointer/Touch/Mouse 跟手拖拽 + 倾斜印章 + 底部按钮 + 键盘快捷键 + 撤回
   - 五维分拣模式：按月份闯关 / 相似连拍PK / 截图专清 / 模糊废片 / 待删回收站二次确认
   - 解压粉碎战报：粒子飞散动画 + WebAudio 粉碎音效 + 4K视频时长折算 + PNG海报导出
   - 商业化闭环：每日免费额度 + ¥28 一次性买断终身版 (无订阅) Paywall 演示
   ========================================================================== */

(function () {
  'use strict';

  // LocalStorage keys strictly prefixed with im9_03_
  var LS_KEYS = {
    DEMO_STATE: 'im9_03_demo_state_v1',
    STATS: 'im9_03_lifetime_stats_v1',
    PRO: 'im9_03_pro_unlocked_v1',
    QUOTA: 'im9_03_daily_quota_v1'
  };

  var FREE_DAILY_LIMIT = 20;
  var MB_PER_MIN_4K = 150; // Realistic HEVC 4K smartphone video ~150 MB/min
  var ahaTrackedSession = false;

  // Application State
  var state = {
    albumSource: 'demo', // 'demo' | 'local'
    demoPhotos: [],
    localPhotos: [],
    currentMode: 'month', // 'month' | 'similar' | 'screenshot' | 'blurry' | 'trash'
    selectedMonth: 'ALL',
    undoStack: [], // Stack of { items: [{ photoId, prevStatus }], quotaUsed: number }
    isPro: false,
    dailyQuota: {
      date: getTodayKey(),
      remaining: FREE_DAILY_LIMIT,
      bonusClaimed: false
    },
    lifetimeStats: {
      reviewedCount: 0,
      purgedCount: 0,
      purgedMB: 0,
      starredCount: 0
    },
    sessionPurgedMB: 0,
    displayedMB: 0,
    mbAnimFrame: null,
    isAnimatingCard: false
  };

  // DOM References
  var SVG_SOUND_ON = '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/></svg>';
  var SVG_SOUND_OFF = '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="23" y1="9" x2="17" y2="15"/><line x1="17" y1="9" x2="23" y2="15"/></svg>';

  var dom = {};

  function getTodayKey() {
    var d = new Date();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return d.getFullYear() + '-' + m + '-' + day;
  }

  function formatDateCN() {
    var d = new Date();
    return (
      d.getFullYear() +
      '年' +
      String(d.getMonth() + 1).padStart(2, '0') +
      '月' +
      String(d.getDate()).padStart(2, '0') +
      '日'
    );
  }

  function formatSpace(mb) {
    if (mb >= 1024) {
      return {
        num: (mb / 1024).toFixed(2),
        unit: 'GB',
        full: (mb / 1024).toFixed(2) + ' GB'
      };
    }
    return {
      num: mb.toFixed(1),
      unit: 'MB',
      full: mb.toFixed(1) + ' MB'
    };
  }

  /* ==========================================================================
     Persistence (im9_03_* LocalStorage)
     ========================================================================== */
  function loadPersistedData() {
    try {
      state.isPro = localStorage.getItem(LS_KEYS.PRO) === '1';

      var rawQuota = localStorage.getItem(LS_KEYS.QUOTA);
      if (rawQuota) {
        var parsedQ = JSON.parse(rawQuota);
        if (parsedQ && parsedQ.date === getTodayKey()) {
          state.dailyQuota = parsedQ;
        }
      }

      var rawStats = localStorage.getItem(LS_KEYS.STATS);
      if (rawStats) {
        var parsedS = JSON.parse(rawStats);
        if (parsedS && typeof parsedS.reviewedCount === 'number') {
          state.lifetimeStats = parsedS;
        }
      }
    } catch (e) {}
  }

  function savePersistedMeta() {
    try {
      localStorage.setItem(LS_KEYS.PRO, state.isPro ? '1' : '0');
      localStorage.setItem(LS_KEYS.QUOTA, JSON.stringify(state.dailyQuota));
      localStorage.setItem(LS_KEYS.STATS, JSON.stringify(state.lifetimeStats));
    } catch (e) {}
  }

  function saveDemoPhotoStates() {
    if (state.albumSource !== 'demo') return;
    try {
      var map = {};
      for (var i = 0; i < state.demoPhotos.length; i++) {
        var p = state.demoPhotos[i];
        if (p.status !== 'pending' || !p.trashSelected) {
          map[p.id] = { s: p.status, t: p.trashSelected ? 1 : 0 };
        }
      }
      localStorage.setItem(LS_KEYS.DEMO_STATE, JSON.stringify(map));
    } catch (e) {}
  }

  function applySavedDemoStates(photos) {
    try {
      var raw = localStorage.getItem(LS_KEYS.DEMO_STATE);
      if (!raw) return;
      var map = JSON.parse(raw);
      if (!map) return;
      for (var i = 0; i < photos.length; i++) {
        var rec = map[photos[i].id];
        if (rec && rec.s) {
          photos[i].status = rec.s;
          photos[i].trashSelected = rec.t !== 0;
        }
      }
    } catch (e) {}
  }

  /* ==========================================================================
     Active Photo Set Helpers
     ========================================================================== */
  function getActivePhotos() {
    return state.albumSource === 'local' ? state.localPhotos : state.demoPhotos;
  }

  function getTrashPhotos() {
    return getActivePhotos().filter(function (p) {
      return p.status === 'trash';
    });
  }

  function computePendingTrashMB() {
    var trash = getTrashPhotos();
    var sum = 0;
    for (var i = 0; i < trash.length; i++) {
      sum += trash[i].sizeMB;
    }
    return sum + state.sessionPurgedMB;
  }

  function getMonthsList() {
    var photos = getActivePhotos();
    var map = {};
    for (var i = 0; i < photos.length; i++) {
      var p = photos[i];
      if (p.status === 'purged') continue;
      if (!map[p.month]) {
        map[p.month] = { total: 0, pending: 0 };
      }
      map[p.month].total++;
      if (p.status === 'pending') map[p.month].pending++;
    }
    var keys = Object.keys(map).sort().reverse();
    return keys.map(function (k) {
      return { month: k, total: map[k].total, pending: map[k].pending };
    });
  }

  function getFilteredQueue() {
    var photos = getActivePhotos();
    var mode = state.currentMode;

    if (mode === 'trash') {
      return getTrashPhotos();
    }

    return photos.filter(function (p) {
      if (p.status !== 'pending') return false;
      if (mode === 'month') {
        return state.selectedMonth === 'ALL' || p.month === state.selectedMonth;
      }
      if (mode === 'similar') {
        return !!p.similarGroupId;
      }
      if (mode === 'screenshot') {
        return p.cv && p.cv.isScreenshot;
      }
      if (mode === 'blurry') {
        return p.cv && p.cv.isBlurry;
      }
      return true;
    });
  }

  function getModeTotalAndReviewed() {
    var photos = getActivePhotos().filter(function (p) {
      if (p.status === 'purged') return false;
      if (state.currentMode === 'month') {
        return state.selectedMonth === 'ALL' || p.month === state.selectedMonth;
      }
      if (state.currentMode === 'similar') return !!p.similarGroupId;
      if (state.currentMode === 'screenshot') return p.cv && p.cv.isScreenshot;
      if (state.currentMode === 'blurry') return p.cv && p.cv.isBlurry;
      return true;
    });
    var reviewed = photos.filter(function (p) {
      return p.status !== 'pending';
    }).length;
    return { total: photos.length, reviewed: reviewed, pending: photos.length - reviewed };
  }

  /* ==========================================================================
     Rolling Space Freed Counter Animation
     ========================================================================== */
  function updateSpaceCounter(deltaMB) {
    var targetMB = computePendingTrashMB();
    var startMB = state.displayedMB;
    var startTime = performance.now();
    var duration = 380;

    if (state.mbAnimFrame) cancelAnimationFrame(state.mbAnimFrame);

    if (typeof deltaMB === 'number' && Math.abs(deltaMB) >= 0.05) {
      var sign = deltaMB > 0 ? '+' : '';
      dom.spaceDeltaPop.textContent = sign + deltaMB.toFixed(1) + ' MB';
      dom.spaceDeltaPop.classList.remove('show');
      void dom.spaceDeltaPop.offsetWidth;
      dom.spaceDeltaPop.classList.add('show');

      dom.spaceMetricBox.classList.add('bump');
      setTimeout(function () {
        dom.spaceMetricBox.classList.remove('bump');
      }, 210);
    }

    function step(now) {
      var t = Math.min(1, (now - startTime) / duration);
      var eased = 1 - Math.pow(1 - t, 3);
      var cur = startMB + (targetMB - startMB) * eased;
      state.displayedMB = cur;
      var fmt = formatSpace(Math.max(0, cur));
      dom.spaceFreedValue.textContent = fmt.num;
      dom.spaceFreedUnit.textContent = fmt.unit;

      if (t < 1) {
        state.mbAnimFrame = requestAnimationFrame(step);
      } else {
        state.displayedMB = targetMB;
      }
    }

    state.mbAnimFrame = requestAnimationFrame(step);
  }

  /* ==========================================================================
     UI Header, Tabs, Context Sub-Bar & Progress Rendering
     ========================================================================== */
  function refreshHeaderAndTabs() {
    var photos = getActivePhotos();

    // Counts for each tab (pending counts for review tabs, active trash count for trash tab)
    var cMonth = 0;
    var cSim = 0;
    var cScreen = 0;
    var cBlur = 0;
    var cTrash = 0;

    for (var i = 0; i < photos.length; i++) {
      var p = photos[i];
      if (p.status === 'trash') cTrash++;
      if (p.status === 'pending') {
        cMonth++;
        if (p.similarGroupId) cSim++;
        if (p.cv && p.cv.isScreenshot) cScreen++;
        if (p.cv && p.cv.isBlurry) cBlur++;
      }
    }

    dom.countMonth.textContent = cMonth;
    dom.countSimilar.textContent = cSim;
    dom.countScreenshot.textContent = cScreen;
    dom.countBlurry.textContent = cBlur;
    dom.countTrash.textContent = cTrash;
    dom.trashQuickCount.textContent = cTrash;

    // Active Mode Tab Highlight
    var tabBtns = dom.modeTabs.querySelectorAll('.mode-tab');
    for (var t = 0; t < tabBtns.length; t++) {
      var m = tabBtns[t].getAttribute('data-mode');
      tabBtns[t].classList.toggle('active', m === state.currentMode);
    }

    // Pro & Quota display
    if (state.isPro) {
      dom.proBadgeText.textContent = 'Pro 终身版';
      dom.btnOpenPaywall.classList.add('is-pro');
      dom.quotaPill.textContent = '终身无限畅滑';
      dom.quotaPill.classList.remove('low-quota');
    } else {
      dom.proBadgeText.textContent = '终身版 ¥28';
      dom.btnOpenPaywall.classList.remove('is-pro');
      dom.quotaPill.textContent = '今日免费 ' + state.dailyQuota.remaining + '/' + FREE_DAILY_LIMIT;
      dom.quotaPill.classList.toggle('low-quota', state.dailyQuota.remaining <= 5);
    }

    // Sound icon
    dom.soundIcon.innerHTML = window.SwipePurgeAudio.isSoundEnabled() ? SVG_SOUND_ON : SVG_SOUND_OFF;

    // Source indicator tag
    if (state.albumSource === 'local') {
      dom.sourceTag.textContent = '本地导入 (' + state.localPhotos.length + '张) · 点此切回示例';
    } else {
      dom.sourceTag.textContent = '示例相册 (30张) · 点此重置';
    }

    // Undo button state
    dom.btnUndo.disabled = state.undoStack.length === 0 || state.currentMode === 'trash';

    // Progress row
    if (state.currentMode === 'trash') {
      var trashMB = getTrashPhotos().reduce(function (acc, item) {
        return acc + item.sizeMB;
      }, 0);
      dom.progressFill.style.width = cTrash > 0 ? '100%' : '0%';
      dom.progressLabel.textContent = '待删回收站共 ' + cTrash + ' 张 (' + trashMB.toFixed(1) + ' MB)';
    } else {
      var prog = getModeTotalAndReviewed();
      var pct = prog.total > 0 ? Math.round((prog.reviewed / prog.total) * 100) : 100;
      dom.progressFill.style.width = pct + '%';
      dom.progressLabel.textContent =
        '已审 ' + prog.reviewed + ' / ' + prog.total + ' 张 · 剩余 ' + prog.pending + ' 张';
    }

    renderContextSubBar();
  }

  function renderContextSubBar() {
    var mode = state.currentMode;
    dom.contextBar.innerHTML = '';

    if (mode === 'trash') {
      dom.contextBar.classList.add('hidden');
      return;
    }
    dom.contextBar.classList.remove('hidden');

    var queue = getFilteredQueue();

    if (mode === 'month') {
      var months = getMonthsList();
      var wrap = document.createElement('div');
      wrap.className = 'month-pills';

      var allPending = months.reduce(function (s, m) {
        return s + m.pending;
      }, 0);

      var allBtn = document.createElement('button');
      allBtn.type = 'button';
      allBtn.className = 'sub-pill' + (state.selectedMonth === 'ALL' ? ' active' : '');
      allBtn.textContent = '全部月份 (' + allPending + ')';
      allBtn.addEventListener('click', function () {
        state.selectedMonth = 'ALL';
        renderAll();
      });
      wrap.appendChild(allBtn);

      months.forEach(function (mObj) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'sub-pill' + (state.selectedMonth === mObj.month ? ' active' : '');
        btn.textContent =
          mObj.month + (mObj.pending === 0 ? ' 已清空' : ' (' + mObj.pending + ')');
        btn.addEventListener('click', function () {
          state.selectedMonth = mObj.month;
          renderAll();
        });
        wrap.appendChild(btn);
      });

      dom.contextBar.appendChild(wrap);
    } else if (mode === 'similar') {
      if (queue.length > 0) {
        var topPhoto = queue[0];
        var groupMembers = getActivePhotos().filter(function (p) {
          return p.similarGroupId === topPhoto.similarGroupId && p.status !== 'purged';
        });

        var strip = document.createElement('div');
        strip.className = 'burst-pk-strip';

        var leftGroup = document.createElement('div');
        leftGroup.style.display = 'flex';
        leftGroup.style.alignItems = 'center';
        leftGroup.style.gap = '7px';
        leftGroup.style.minWidth = '0';

        var thumbs = document.createElement('div');
        thumbs.className = 'burst-thumbs';
        groupMembers.forEach(function (gm) {
          var tw = document.createElement('div');
          tw.className = 'burst-thumb-wrap' + (gm.id === topPhoto.id ? ' current' : '');
          var im = document.createElement('img');
          im.src = gm.src;
          im.alt = gm.title;
          tw.appendChild(im);
          if (gm.isGroupBest) {
            var cr = document.createElement('span');
            cr.className = 'burst-crown';
            cr.textContent = '首';
            tw.appendChild(cr);
          }
          thumbs.appendChild(tw);
        });

        var txt = document.createElement('span');
        txt.className = 'burst-info-txt';
        txt.textContent =
          '连拍组#' + topPhoto.similarGroupIndex + ' · 相似' + topPhoto.similarityPct + '%';

        leftGroup.appendChild(thumbs);
        leftGroup.appendChild(txt);
        strip.appendChild(leftGroup);

        var pendingInGroup = groupMembers.filter(function (gm) {
          return gm.status === 'pending';
        });
        if (pendingInGroup.length >= 2) {
          var smartBtn = document.createElement('button');
          smartBtn.type = 'button';
          smartBtn.className = 'smart-action-chip';
          smartBtn.textContent = '留最佳删其余';
          smartBtn.addEventListener('click', function () {
            smartCleanBurstGroup(topPhoto.similarGroupId);
          });
          strip.appendChild(smartBtn);
        }

        dom.contextBar.appendChild(strip);
      } else {
        var infoSim = document.createElement('span');
        infoSim.className = 'burst-info-txt';
        infoSim.textContent = '已归组相似连拍 · 每组预选最清晰 1 张';
        dom.contextBar.appendChild(infoSim);
      }
    } else if (mode === 'screenshot' || mode === 'blurry') {
      var info = document.createElement('span');
      info.className = 'burst-info-txt';
      info.textContent =
        mode === 'screenshot'
          ? '已筛选手机长截图与过期凭证'
          : '已挑出手抖失焦与模糊照';
      dom.contextBar.appendChild(info);

      if (queue.length > 0) {
        var batchBtn = document.createElement('button');
        batchBtn.type = 'button';
        batchBtn.className = 'smart-action-chip';
        batchBtn.textContent = '一键全移回收站 (' + queue.length + '张)';
        batchBtn.addEventListener('click', function () {
          batchTrashCurrentQueue(queue);
        });
        dom.contextBar.appendChild(batchBtn);
      }
    }
  }

  /* ==========================================================================
     Quota Check & Commercialization Gate
     ========================================================================== */
  function canConsumeQuota(countNeeded) {
    if (state.isPro) return true;
    if (state.dailyQuota.remaining >= countNeeded) return true;
    openPaywallModal(
      '今日免费 ' +
        FREE_DAILY_LIMIT +
        ' 张极速清理额度不足（剩余 ' +
        state.dailyQuota.remaining +
        ' 张），一次买断 ¥28 终身畅滑无限制！'
    );
    return false;
  }

  function consumeQuota(amount) {
    if (state.isPro) return;
    state.dailyQuota.remaining = Math.max(0, state.dailyQuota.remaining - amount);
    savePersistedMeta();
  }

  /* ==========================================================================
     Smart Batch Helpers (Burst Keep-Best & Batch Trash)
     ========================================================================== */
  function smartCleanBurstGroup(groupId) {
    var members = getActivePhotos().filter(function (p) {
      return p.similarGroupId === groupId && p.status === 'pending';
    });
    if (members.length === 0) return;
    if (!canConsumeQuota(members.length)) return;

    var undoItems = [];
    var addedMB = 0;
    var trashedCnt = 0;

    members.forEach(function (p) {
      undoItems.push({ photoId: p.id, prevStatus: p.status });
      if (p.isGroupBest) {
        p.status = 'kept';
      } else {
        p.status = 'trash';
        p.trashSelected = true;
        addedMB += p.sizeMB;
        trashedCnt++;
      }
    });

    consumeQuota(members.length);
    state.lifetimeStats.reviewedCount += members.length;
    state.undoStack.push({ items: undoItems, quotaUsed: state.isPro ? 0 : members.length });
    saveDemoPhotoStates();
    savePersistedMeta();

    window.SwipePurgeAudio.playSwipeLeft();
    pulseTrashButton();
    updateSpaceCounter(addedMB);
    showToast('已保留组内最高清最佳照，其余 ' + trashedCnt + ' 张移入回收站');
    renderAll();
  }

  function batchTrashCurrentQueue(queue) {
    if (!queue || queue.length === 0) return;
    var allowedCount = state.isPro
      ? queue.length
      : Math.min(queue.length, state.dailyQuota.remaining);

    if (allowedCount <= 0) {
      canConsumeQuota(1);
      return;
    }

    var slice = queue.slice(0, allowedCount);
    var undoItems = [];
    var addedMB = 0;

    slice.forEach(function (p) {
      undoItems.push({ photoId: p.id, prevStatus: p.status });
      p.status = 'trash';
      p.trashSelected = true;
      addedMB += p.sizeMB;
    });

    consumeQuota(slice.length);
    state.lifetimeStats.reviewedCount += slice.length;
    state.undoStack.push({ items: undoItems, quotaUsed: state.isPro ? 0 : slice.length });
    saveDemoPhotoStates();
    savePersistedMeta();

    window.SwipePurgeAudio.playSwipeLeft();
    pulseTrashButton();
    updateSpaceCounter(addedMB);
    showToast('已批量将 ' + slice.length + ' 张废片移入待删回收站');
    renderAll();

    if (allowedCount < queue.length) {
      setTimeout(function () {
        canConsumeQuota(1);
      }, 360);
    }
  }

  /* ==========================================================================
     Card Stack Rendering & Tantan/Tinder Physics Engine
     ========================================================================== */
  function buildCardElement(photo, stackIndex) {
    var card = document.createElement('article');
    card.className = 'photo-card';
    card.setAttribute('data-id', photo.id);

    // Underlying stack visual depth
    if (stackIndex === 0) {
      card.style.zIndex = '10';
      card.style.transform = 'translate3d(0, 0, 0) scale(1)';
      card.style.opacity = '1';
    } else if (stackIndex === 1) {
      card.style.zIndex = '9';
      card.style.transform = 'translate3d(0, 11px, 0) scale(0.955)';
      card.style.opacity = '0.9';
      card.style.pointerEvents = 'none';
    } else {
      card.style.zIndex = '8';
      card.style.transform = 'translate3d(0, 22px, 0) scale(0.91)';
      card.style.opacity = '0.68';
      card.style.pointerEvents = 'none';
    }

    var isTallScreenshot = photo.cv && photo.cv.isScreenshot;

    // Darkroom Badges HTML (matte, emoji-free, zero algorithm jargon)
    var badgesHtml = '';
    if (photo.cv && photo.cv.isBlurry) {
      badgesHtml += '<span class="cv-badge cv-badge-blur">疑似模糊</span>';
    }
    if (photo.cv && photo.cv.isScreenshot) {
      badgesHtml += '<span class="cv-badge cv-badge-screen">截图</span>';
    }
    if (photo.similarGroupId) {
      badgesHtml +=
        '<span class="cv-badge cv-badge-sim">连拍 #' +
        photo.similarGroupIndex +
        '</span>';
      if (photo.isGroupBest) {
        badgesHtml += '<span class="cv-badge cv-badge-best">推荐留存</span>';
      }
    }

    var heavyClass = photo.sizeMB >= 16 ? ' heavy-file' : '';
    var sizeText = photo.sizeMB.toFixed(1) + ' MB';

    card.innerHTML =
      '<div class="card-media-box">' +
      '  <img class="card-ambient-bg" src="' + photo.src + '" alt="" aria-hidden="true" />' +
      '  <img class="card-main-img' + (isTallScreenshot ? ' fit-contain' : '') + '" src="' + photo.src + '" alt="' + escapeHtml(photo.title) + '" draggable="false" />' +
      '</div>' +
      '<div class="card-tint-layer"></div>' +
      '<div class="card-top-bar">' +
      '  <div class="cv-badges-col">' + badgesHtml + '</div>' +
      '  <div class="size-chip-group">' +
      '    <span class="card-size-pill' + heavyClass + '">' + sizeText + '</span>' +
      '    <button type="button" class="card-inspect-btn" data-inspect="' + photo.id + '">详情</button>' +
      '  </div>' +
      '</div>' +
      '<div class="swipe-stamp stamp-delete">删除 DELETE</div>' +
      '<div class="swipe-stamp stamp-keep">保留 KEEP</div>' +
      '<div class="swipe-stamp stamp-star">年度精选</div>' +
      '<div class="card-meta-footer">' +
      '  <div class="card-title-row">' +
      '    <h3 class="card-photo-title">' + escapeHtml(photo.title) + '</h3>' +
      '    <span class="card-photo-date">' + escapeHtml(photo.month) + '</span>' +
      '  </div>' +
      '  <div class="card-exif-row">' +
      '    <span>' + photo.exifW + '×' + photo.exifH + '</span>' +
      '    <span>· ' + escapeHtml(photo.camera) + '</span>' +
      (photo.cv && photo.cv.isBlurry ? '    <span class="telemetry-tag">画面偏糊</span>' : '    <span class="telemetry-tag">画面清晰</span>') +
      '  </div>' +
      '</div>';

    var inspectBtn = card.querySelector('.card-inspect-btn');
    if (inspectBtn) {
      inspectBtn.addEventListener('pointerdown', function (ev) {
        ev.stopPropagation();
      });
      inspectBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        openInspectorModal(photo);
      });
    }

    if (stackIndex === 0) {
      attachCardSwipePhysics(card, photo);
    }

    return card;
  }

  function attachCardSwipePhysics(card, photo) {
    var dragging = false;
    var startX = 0;
    var startY = 0;
    var curX = 0;
    var curY = 0;
    var lastX = 0;
    var lastY = 0;
    var lastT = 0;
    var vx = 0;
    var vy = 0;

    var tintLayer = card.querySelector('.card-tint-layer');
    var stampDel = card.querySelector('.stamp-delete');
    var stampKeep = card.querySelector('.stamp-keep');
    var stampStar = card.querySelector('.stamp-star');

    function updateVisualFeedback(dx, dy) {
      var rot = dx * 0.055;
      card.style.transform = 'translate3d(' + dx + 'px, ' + dy + 'px, 0) rotate(' + rot + 'deg)';

      // Smoothly lift 2nd card underneath
      var secondCard = dom.cardStack.children[1];
      if (secondCard) {
        var progress = Math.min(1, Math.hypot(dx, dy) / 130);
        var sc = 0.955 + 0.045 * progress;
        var ty = 11 * (1 - progress);
        secondCard.style.transform = 'translate3d(0, ' + ty.toFixed(1) + 'px, 0) scale(' + sc.toFixed(3) + ')';
        secondCard.style.opacity = (0.9 + 0.1 * progress).toFixed(2);
      }

      // Reset stamps
      stampDel.style.opacity = '0';
      stampKeep.style.opacity = '0';
      stampStar.style.opacity = '0';
      tintLayer.style.opacity = '0';

      var isUpIntent = dy < -32 && Math.abs(dy) > Math.abs(dx) * 1.15;
      if (isUpIntent) {
        var upAlpha = Math.min(1, (-dy - 28) / 70);
        stampStar.style.opacity = String(upAlpha);
        stampStar.style.transform = 'translateX(-50%) scale(' + (0.82 + 0.22 * upAlpha).toFixed(2) + ')';
        tintLayer.style.background = 'linear-gradient(180deg, rgba(250, 204, 21, 0.28), transparent)';
        tintLayer.style.opacity = String(upAlpha * 0.85);
      } else if (dx < -18) {
        var leftAlpha = Math.min(1, (-dx - 18) / 72);
        stampDel.style.opacity = String(leftAlpha);
        stampDel.style.transform = 'rotate(15deg) scale(' + (0.8 + 0.24 * leftAlpha).toFixed(2) + ')';
        tintLayer.style.background = 'rgba(244, 63, 94, 0.34)';
        tintLayer.style.opacity = String(leftAlpha * 0.85);
      } else if (dx > 18) {
        var rightAlpha = Math.min(1, (dx - 18) / 72);
        stampKeep.style.opacity = String(rightAlpha);
        stampKeep.style.transform = 'rotate(-15deg) scale(' + (0.8 + 0.24 * rightAlpha).toFixed(2) + ')';
        tintLayer.style.background = 'rgba(16, 185, 129, 0.3)';
        tintLayer.style.opacity = String(rightAlpha * 0.85);
      }
    }

    function resetCardSpring() {
      card.classList.add('is-animating');
      card.style.transform = 'translate3d(0, 0, 0) rotate(0deg)';
      stampDel.style.opacity = '0';
      stampKeep.style.opacity = '0';
      stampStar.style.opacity = '0';
      tintLayer.style.opacity = '0';

      var secondCard = dom.cardStack.children[1];
      if (secondCard) {
        secondCard.style.transition = 'transform 0.28s ease, opacity 0.28s ease';
        secondCard.style.transform = 'translate3d(0, 11px, 0) scale(0.955)';
        secondCard.style.opacity = '0.9';
        setTimeout(function () {
          if (secondCard) secondCard.style.transition = '';
        }, 290);
      }

      setTimeout(function () {
        card.classList.remove('is-animating');
      }, 340);
    }

    function onStart(clientX, clientY) {
      if (state.isAnimatingCard) return;
      dragging = true;
      card.classList.remove('is-animating');
      startX = clientX;
      startY = clientY;
      curX = 0;
      curY = 0;
      lastX = clientX;
      lastY = clientY;
      lastT = performance.now();
      vx = 0;
      vy = 0;
    }

    function onMove(clientX, clientY) {
      if (!dragging) return;
      var now = performance.now();
      var dt = Math.max(1, now - lastT);
      vx = (clientX - lastX) / dt;
      vy = (clientY - lastY) / dt;
      lastX = clientX;
      lastY = clientY;
      lastT = now;

      curX = clientX - startX;
      curY = clientY - startY;
      updateVisualFeedback(curX, curY);
    }

    function onEnd() {
      if (!dragging) return;
      dragging = false;

      var isUpSwipe =
        (curY < -92 || (curY < -44 && vy < -0.58)) && Math.abs(curY) > Math.abs(curX) * 1.1;
      var isLeftSwipe = curX < -88 || (curX < -38 && vx < -0.55);
      var isRightSwipe = curX > 88 || (curX > 38 && vx > 0.55);

      if (isUpSwipe) {
        triggerCardAction('star', card, photo, curX, curY);
      } else if (isLeftSwipe) {
        triggerCardAction('trash', card, photo, curX, curY);
      } else if (isRightSwipe) {
        triggerCardAction('keep', card, photo, curX, curY);
      } else {
        resetCardSpring();
      }
    }

    if (window.PointerEvent) {
      card.addEventListener('pointerdown', function (e) {
        if (e.button && e.button !== 0) return;
        e.preventDefault();
        try {
          card.setPointerCapture(e.pointerId);
        } catch (err) {}
        onStart(e.clientX, e.clientY);
      });
      card.addEventListener('pointermove', function (e) {
        if (!dragging) return;
        e.preventDefault();
        onMove(e.clientX, e.clientY);
      });
      card.addEventListener('pointerup', function () {
        onEnd();
      });
      card.addEventListener('pointercancel', function () {
        onEnd();
      });
    } else {
      // Fallback for older touch/mouse environments
      card.addEventListener(
        'touchstart',
        function (e) {
          if (e.touches.length > 0) onStart(e.touches[0].clientX, e.touches[0].clientY);
        },
        { passive: true }
      );
      card.addEventListener(
        'touchmove',
        function (e) {
          if (!dragging || e.touches.length === 0) return;
          e.preventDefault();
          onMove(e.touches[0].clientX, e.touches[0].clientY);
        },
        { passive: false }
      );
      card.addEventListener('touchend', onEnd);
      card.addEventListener('mousedown', function (e) {
        onStart(e.clientX, e.clientY);
      });
      window.addEventListener('mousemove', function (e) {
        onMove(e.clientX, e.clientY);
      });
      window.addEventListener('mouseup', onEnd);
    }
  }

  /**
   * Executes card fly-out animation, plays WebAudio sound, updates state & rolling MB
   */
  function triggerCardAction(action, cardEl, photoObj, fromDx, fromDy) {
    if (state.isAnimatingCard) return;

    var queue = getFilteredQueue();
    var photo = photoObj || queue[0];
    var card = cardEl || dom.cardStack.children[0];
    if (!photo || !card) return;

    // Commercialization Daily Free Quota Check
    if (!canConsumeQuota(1)) {
      if (card) {
        card.classList.add('is-animating');
        card.style.transform = 'translate3d(0, 0, 0) rotate(0deg)';
        var stamps = card.querySelectorAll('.swipe-stamp, .card-tint-layer');
        for (var i = 0; i < stamps.length; i++) stamps[i].style.opacity = '0';
      }
      return;
    }

    state.isAnimatingCard = true;

    // Show stamp clearly even when triggered via dock button or keyboard
    var tint = card.querySelector('.card-tint-layer');
    if (action === 'trash') {
      var sd = card.querySelector('.stamp-delete');
      if (sd) {
        sd.style.opacity = '1';
        sd.style.transform = 'rotate(15deg) scale(1.04)';
      }
      if (tint) {
        tint.style.background = 'rgba(244, 63, 94, 0.34)';
        tint.style.opacity = '0.85';
      }
      window.SwipePurgeAudio.playSwipeLeft();
    } else if (action === 'keep') {
      var sk = card.querySelector('.stamp-keep');
      if (sk) {
        sk.style.opacity = '1';
        sk.style.transform = 'rotate(-15deg) scale(1.04)';
      }
      if (tint) {
        tint.style.background = 'rgba(16, 185, 129, 0.28)';
        tint.style.opacity = '0.85';
      }
      window.SwipePurgeAudio.playSwipeRight();
    } else if (action === 'star') {
      var ss = card.querySelector('.stamp-star');
      if (ss) {
        ss.style.opacity = '1';
        ss.style.transform = 'translateX(-50%) scale(1.05)';
      }
      if (tint) {
        tint.style.background = 'linear-gradient(180deg, rgba(250, 204, 21, 0.32), transparent)';
        tint.style.opacity = '0.9';
      }
      window.SwipePurgeAudio.playSwipeUp();
    }

    // Animate 2nd card smoothly to front
    var secondCard = dom.cardStack.children[1];
    if (secondCard) {
      secondCard.style.transition = 'transform 0.28s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.28s ease';
      secondCard.style.transform = 'translate3d(0, 0, 0) scale(1)';
      secondCard.style.opacity = '1';
    }

    // Fly-out vector
    card.classList.add('fly-out');
    if (action === 'trash') {
      card.style.transform =
        'translate3d(-520px, ' + ((fromDy || 0) * 1.15 + 24) + 'px, 0) rotate(-26deg)';
    } else if (action === 'keep') {
      card.style.transform =
        'translate3d(520px, ' + ((fromDy || 0) * 1.15 + 24) + 'px, 0) rotate(26deg)';
    } else {
      card.style.transform =
        'translate3d(' + ((fromDx || 0) * 0.4) + 'px, -560px, 0) scale(0.92)';
    }
    card.style.opacity = '0';

    // Update underlying state immediately so Space Counter jumps right on flick!
    var prevStatus = photo.status;
    if (action === 'trash') {
      photo.status = 'trash';
      photo.trashSelected = true;
      pulseTrashButton();
      updateSpaceCounter(photo.sizeMB);
      showUndoToast('已移入待删 · 点此撤回 ↩');
      if (!ahaTrackedSession && window.MatrixSDK) {
        ahaTrackedSession = true;
        window.MatrixSDK.track('aha_moment', {
          action: 'swipe_left_clean',
          photo_id: photo.id,
          size_mb: photo.sizeMB
        });
      }
    } else if (action === 'star') {
      photo.status = 'starred';
      state.lifetimeStats.starredCount++;
      showToast('⭐ 已设为年度精选收藏！');
    } else {
      photo.status = 'kept';
    }

    var usedQuota = state.isPro ? 0 : 1;
    consumeQuota(1);
    state.lifetimeStats.reviewedCount++;
    if (state.lifetimeStats.reviewedCount > 0 && state.lifetimeStats.reviewedCount % 20 === 0) {
      showToast('已连审 ' + state.lifetimeStats.reviewedCount + ' 张 · 节奏真棒！');
    }
    state.undoStack.push({
      items: [{ photoId: photo.id, prevStatus: prevStatus, wasStarred: action === 'star' }],
      quotaUsed: usedQuota
    });

    saveDemoPhotoStates();
    savePersistedMeta();

    setTimeout(function () {
      state.isAnimatingCard = false;
      renderAll();
    }, 270);
  }

  function handleUndo() {
    if (state.isAnimatingCard || state.undoStack.length === 0) return;

    var lastOp = state.undoStack.pop();
    var photos = getActivePhotos();
    var map = {};
    for (var i = 0; i < photos.length; i++) map[photos[i].id] = photos[i];

    var reversedTrashMB = 0;
    lastOp.items.forEach(function (entry) {
      var p = map[entry.photoId];
      if (!p) return;
      if (p.status === 'trash') reversedTrashMB -= p.sizeMB;
      if (entry.wasStarred && state.lifetimeStats.starredCount > 0) {
        state.lifetimeStats.starredCount--;
      }
      p.status = entry.prevStatus;
    });

    if (!state.isPro && lastOp.quotaUsed > 0) {
      state.dailyQuota.remaining = Math.min(
        FREE_DAILY_LIMIT + 30,
        state.dailyQuota.remaining + lastOp.quotaUsed
      );
    }
    state.lifetimeStats.reviewedCount = Math.max(
      0,
      state.lifetimeStats.reviewedCount - lastOp.items.length
    );

    saveDemoPhotoStates();
    savePersistedMeta();

    window.SwipePurgeAudio.playUndo();
    if (reversedTrashMB !== 0) {
      updateSpaceCounter(reversedTrashMB);
    }
    showToast('↩️ 已撤回上一张操作');
    renderAll();

    // Subtle fly-back entrance animation on restored top card
    var topCard = dom.cardStack.children[0];
    if (topCard) {
      topCard.style.transform = 'translate3d(-140px, -18px, 0) rotate(-9deg) scale(0.96)';
      topCard.style.opacity = '0.5';
      requestAnimationFrame(function () {
        topCard.classList.add('is-animating');
        topCard.style.transform = 'translate3d(0, 0, 0) rotate(0deg) scale(1)';
        topCard.style.opacity = '1';
        setTimeout(function () {
          topCard.classList.remove('is-animating');
        }, 320);
      });
    }
  }

  function pulseTrashButton() {
    dom.btnQuickTrash.classList.remove('pulse');
    void dom.btnQuickTrash.offsetWidth;
    dom.btnQuickTrash.classList.add('pulse');
  }

  /* ==========================================================================
     Deck & Empty State Rendering
     ========================================================================== */
  function renderDeck() {
    var queue = getFilteredQueue();
    dom.cardStack.innerHTML = '';

    var hasCards = queue.length > 0;
    dom.btnSwipeLeft.disabled = !hasCards;
    dom.btnSwipeUp.disabled = !hasCards;
    dom.btnSwipeRight.disabled = !hasCards;

    if (!hasCards) {
      dom.cardStack.classList.add('hidden');
      dom.deckEmptyState.classList.remove('hidden');
      renderEmptyDeckActions();
      return;
    }

    dom.cardStack.classList.remove('hidden');
    dom.deckEmptyState.classList.add('hidden');

    // Render up to 3 top cards in reverse DOM or z-index order (0 on top)
    var maxStack = Math.min(3, queue.length);
    for (var i = 0; i < maxStack; i++) {
      var cardEl = buildCardElement(queue[i], i);
      dom.cardStack.appendChild(cardEl);
    }
  }

  function renderEmptyDeckActions() {
    var trashList = getTrashPhotos();
    var trashMB = trashList.reduce(function (s, p) {
      return s + p.sizeMB;
    }, 0);
    var allPending = getActivePhotos().filter(function (p) {
      return p.status === 'pending';
    }).length;

    dom.emptyCtaGroup.innerHTML = '';

    if (trashList.length > 0) {
      dom.emptyIcon.textContent = '已完成';
      dom.emptyTitle.textContent = '本分类审阅完毕！待删区已就绪';
      dom.emptyDesc.textContent =
        '待删回收站共有 ' +
        trashList.length +
        ' 张废片（约 ' +
        trashMB.toFixed(1) +
        ' MB），快去二次确认并一键粉碎释放空间！';

      var goTrashBtn = document.createElement('button');
      goTrashBtn.type = 'button';
      goTrashBtn.className = 'danger-pill-btn';
      goTrashBtn.textContent =
        '前往待删回收站粉碎 (' + trashList.length + '张 · ' + trashMB.toFixed(1) + ' MB)';
      goTrashBtn.addEventListener('click', function () {
        switchMode('trash');
      });
      dom.emptyCtaGroup.appendChild(goTrashBtn);
    } else {
      dom.emptyIcon.textContent = '已完成';
      dom.emptyTitle.textContent = '太清爽了！当前分类零待审照片';
      dom.emptyDesc.textContent =
        allPending > 0
          ? '当前筛选分类已清理干净，全相册还有 ' + allPending + ' 张照片等待审阅。'
          : '恭喜通关！整本相册已全部审阅完毕，也可以导入您的真机本地照片继续清理。';
    }

    if (allPending > 0 && (state.currentMode !== 'month' || state.selectedMonth !== 'ALL')) {
      var allMonthBtn = document.createElement('button');
      allMonthBtn.type = 'button';
      allMonthBtn.className = 'primary-pill-btn';
      allMonthBtn.textContent = '查看全部剩余待审照片 (' + allPending + '张)';
      allMonthBtn.addEventListener('click', function () {
        state.selectedMonth = 'ALL';
        switchMode('month');
      });
      dom.emptyCtaGroup.appendChild(allMonthBtn);
    }

    var resetBtn = document.createElement('button');
    resetBtn.type = 'button';
    resetBtn.className = 'secondary-pill-btn';
    resetBtn.textContent =
      state.albumSource === 'demo' ? '重新加载 30 张演示相册' : '切换回 30 张内置演示相册';
    resetBtn.addEventListener('click', function () {
      resetOrSwitchToDemo(true);
    });
    dom.emptyCtaGroup.appendChild(resetBtn);
  }

  /* ==========================================================================
     Trash Secondary Confirmation View & Particle Shredder Purge
     ========================================================================== */
  function renderTrashView() {
    var trashItems = getTrashPhotos();
    dom.trashGrid.innerHTML = '';

    if (trashItems.length === 0) {
      dom.trashGrid.classList.add('hidden');
      dom.trashFooterBar.classList.add('hidden');
      dom.trashEmptyBox.classList.remove('hidden');
      return;
    }

    dom.trashGrid.classList.remove('hidden');
    dom.trashFooterBar.classList.remove('hidden');
    dom.trashEmptyBox.classList.add('hidden');

    var checkedCount = 0;
    var checkedMB = 0;

    trashItems.forEach(function (photo) {
      if (photo.trashSelected) {
        checkedCount++;
        checkedMB += photo.sizeMB;
      }

      var cell = document.createElement('div');
      cell.className = 'trash-item ' + (photo.trashSelected ? 'checked' : 'unchecked');

      var tagLabel = '待删';
      if (photo.cv && photo.cv.isBlurry) tagLabel = '模糊';
      else if (photo.cv && photo.cv.isScreenshot) tagLabel = '截图';
      else if (photo.similarGroupId) tagLabel = '连拍';

      cell.innerHTML =
        '<img src="' + photo.src + '" alt="' + escapeHtml(photo.title) + '" />' +
        '<div class="trash-check-pill">' + (photo.trashSelected ? '✓' : '') + '</div>' +
        '<button type="button" class="trash-restore-mini" title="恢复保留此照片">↩️ 恢复</button>' +
        '<div class="trash-item-foot">' +
        '  <span>' + tagLabel + '</span>' +
        '  <span>' + photo.sizeMB.toFixed(1) + 'M</span>' +
        '</div>';

      cell.addEventListener('click', function (ev) {
        if (ev.target.closest('.trash-restore-mini')) return;
        photo.trashSelected = !photo.trashSelected;
        saveDemoPhotoStates();
        renderTrashView();
      });

      var restoreBtn = cell.querySelector('.trash-restore-mini');
      restoreBtn.addEventListener('click', function (ev) {
        ev.stopPropagation();
        photo.status = 'kept';
        photo.trashSelected = true;
        saveDemoPhotoStates();
        window.SwipePurgeAudio.playUndo();
        updateSpaceCounter(-photo.sizeMB);
        showToast('↩️ 已恢复保留《' + photo.title + '》');
        renderAll();
      });

      dom.trashGrid.appendChild(cell);
    });

    dom.trashCheckedSummary.textContent =
      '已勾选 ' + checkedCount + ' / ' + trashItems.length + ' 张废片';
    dom.trashCheckedSize.textContent = '预计释放 ' + formatSpace(checkedMB).full;
    dom.btnPurgeConfirm.disabled = checkedCount === 0;
    dom.btnPurgeConfirm.querySelector('span').textContent =
      checkedCount > 0
        ? '彻底粉碎释放 (' + formatSpace(checkedMB).full + ')'
        : '请勾选要粉碎的废片';
  }

  function executePermanentPurge() {
    var trashItems = getTrashPhotos();
    var toPurge = trashItems.filter(function (p) {
      return p.trashSelected;
    });
    if (toPurge.length === 0) return;

    var freedNowMB = 0;
    var hasLocalPhoto = false;

    toPurge.forEach(function (p) {
      p.status = 'purged';
      freedNowMB += p.sizeMB;
      if (p.source === 'local') hasLocalPhoto = true;
    });

    // Any unchecked items in trash remain safely or can be kept
    state.sessionPurgedMB += freedNowMB;
    state.lifetimeStats.purgedCount += toPurge.length;
    state.lifetimeStats.purgedMB =
      Math.round((state.lifetimeStats.purgedMB + freedNowMB) * 10) / 10;

    // Clear purged items from undo stack so they aren't resurrected after shredding
    var purgedIds = {};
    toPurge.forEach(function (p) {
      purgedIds[p.id] = true;
    });
    state.undoStack = state.undoStack.filter(function (op) {
      return op.items.every(function (it) {
        return !purgedIds[it.photoId];
      });
    });

    saveDemoPhotoStates();
    savePersistedMeta();

    // Trigger Decompressing Audio + Fullscreen Particle Disintegration FX!
    window.SwipePurgeAudio.playPurgeShred();
    launchParticleExplosionFX();
    updateSpaceCounter(0);
    renderAll();

    // Open High-Aesthetic Battle Report Card right as particles burst
    setTimeout(function () {
      openBattleReportModal(freedNowMB, toPurge.length, hasLocalPhoto);
    }, 420);
  }

  /* ==========================================================================
     Fullscreen Particle Disintegration FX Engine (#fxCanvas)
     ========================================================================== */
  function launchParticleExplosionFX() {
    var canvas = dom.fxCanvas;
    var ctx = canvas.getContext('2d');
    var dpr = Math.min(2, window.devicePixelRatio || 1);
    var w = window.innerWidth;
    var h = window.innerHeight;
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    var palette = ['#6366f1', '#8b5cf6', '#f43f5e', '#fde047', '#38bdf8', '#34d399', '#ec4899'];
    var particles = [];
    var cx = w * 0.5;
    var cy = h * 0.55;

    for (var i = 0; i < 135; i++) {
      var angle = Math.random() * Math.PI * 2;
      var speed = 3 + Math.random() * 11;
      particles.push({
        x: cx + (Math.random() - 0.5) * 220,
        y: cy + (Math.random() - 0.5) * 180,
        vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed - 3.5,
        size: 4 + Math.random() * 7,
        rot: Math.random() * Math.PI,
        vRot: (Math.random() - 0.5) * 0.25,
        color: palette[i % palette.length],
        alpha: 1,
        decay: 0.012 + Math.random() * 0.014
      });
    }

    function animate() {
      ctx.clearRect(0, 0, w, h);
      var alive = 0;
      for (var i = 0; i < particles.length; i++) {
        var pt = particles[i];
        if (pt.alpha <= 0) continue;
        alive++;
        pt.x += pt.vx;
        pt.y += pt.vy;
        pt.vy += 0.18; // gravity
        pt.vx *= 0.985;
        pt.rot += pt.vRot;
        pt.alpha -= pt.decay;

        ctx.save();
        ctx.globalAlpha = Math.max(0, pt.alpha);
        ctx.translate(pt.x, pt.y);
        ctx.rotate(pt.rot);
        ctx.fillStyle = pt.color;
        ctx.fillRect(-pt.size * 0.5, -pt.size * 0.5, pt.size, pt.size * 0.72);
        ctx.restore();
      }

      if (alive > 0) {
        requestAnimationFrame(animate);
      } else {
        ctx.clearRect(0, 0, w, h);
      }
    }

    requestAnimationFrame(animate);
  }

  /* ==========================================================================
     《手机瘦身战报卡》 Modal & Offline Canvas PNG Poster Generator
     ========================================================================== */
  function openBattleReportModal(justFreedMB, justPurgedCount, hasLocalPhoto) {
    var totalMB = Math.max(justFreedMB, state.lifetimeStats.purgedMB);
    var fmt = formatSpace(totalMB);
    var videoMins = (totalMB / MB_PER_MIN_4K).toFixed(1);

    dom.reportDateStr.textContent =
      formatDateCN() + ' · 本次粉碎 ' + justPurgedCount + ' 张 (' + justFreedMB.toFixed(1) + ' MB)';
    dom.reportHeroSpace.textContent = fmt.full;
    dom.reportVideoEquiv.textContent = '折算可多拍约 ' + videoMins + ' 分钟 4K 高清视频';
    dom.reportReviewedCount.textContent = String(state.lifetimeStats.reviewedCount);
    dom.reportPurgedCount.textContent = String(state.lifetimeStats.purgedCount);
    dom.reportStarredCount.textContent = String(state.lifetimeStats.starredCount);

    dom.reportLocalNote.classList.toggle('hidden', !hasLocalPhoto);
    dom.reportModal.classList.remove('hidden');
  }

  function downloadBattlePosterPNG() {
    var c = document.createElement('canvas');
    var w = 720;
    var h = 940;
    c.width = w;
    c.height = h;
    var ctx = c.getContext('2d');

    var grad = ctx.createLinearGradient(0, 0, w, h);
    grad.addColorStop(0, '#4f46e5');
    grad.addColorStop(0.5, '#7c3aed');
    grad.addColorStop(1, '#db2777');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, w, h);

    // Decorative ambient circles
    ctx.fillStyle = 'rgba(255, 255, 255, 0.1)';
    ctx.beginPath();
    ctx.arc(110, 110, 170, 0, Math.PI * 2);
    ctx.arc(620, 820, 210, 0, Math.PI * 2);
    ctx.fill();

    ctx.textAlign = 'center';
    ctx.fillStyle = 'rgba(255,255,255,0.22)';
    ctx.beginPath();
    ctx.roundRect(180, 56, 360, 44, 22);
    ctx.fill();

    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 20px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('手机瘦身战报卡 · SWIPEPURGE', w / 2, 85);

    ctx.font = '900 44px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('相册废片清理大作战', w / 2, 168);

    ctx.fillStyle = 'rgba(255,255,255,0.85)';
    ctx.font = '22px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText(formatDateCN() + ' · 100% 本机离线隐私计算', w / 2, 212);

    // Hero Space Box
    ctx.fillStyle = 'rgba(15, 23, 42, 0.34)';
    ctx.beginPath();
    ctx.roundRect(64, 256, w - 128, 260, 28);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.32)';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = 'rgba(255,255,255,0.88)';
    ctx.font = 'bold 24px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('累计成功释放存储空间', w / 2, 314);

    var totalMB = state.lifetimeStats.purgedMB;
    var fmt = formatSpace(totalMB);
    var videoMins = (totalMB / MB_PER_MIN_4K).toFixed(1);

    ctx.fillStyle = '#fde047';
    ctx.font = '900 84px -apple-system, sans-serif';
    ctx.fillText(fmt.full, w / 2, 412);

    ctx.fillStyle = '#ffffff';
    ctx.font = 'bold 25px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('折算可多拍约 ' + videoMins + ' 分钟 4K 高清视频', w / 2, 474);

    // 3 Stats Columns
    var statsArr = [
      [String(state.lifetimeStats.reviewedCount), '累计审阅(张)'],
      [String(state.lifetimeStats.purgedCount), '粉碎废片(张)'],
      [String(state.lifetimeStats.starredCount), '年度精选 ⭐']
    ];
    statsArr.forEach(function (st, idx) {
      var bx = 64 + idx * 204;
      ctx.fillStyle = 'rgba(15, 23, 42, 0.3)';
      ctx.beginPath();
      ctx.roundRect(bx, 552, 184, 156, 22);
      ctx.fill();

      ctx.fillStyle = '#ffffff';
      ctx.font = '900 44px -apple-system, sans-serif';
      ctx.fillText(st[0], bx + 92, 628);

      ctx.fillStyle = 'rgba(255,255,255,0.82)';
      ctx.font = '21px -apple-system, "PingFang SC", sans-serif';
      ctx.fillText(st[1], bx + 92, 676);
    });

    // Footer Seal
    ctx.fillStyle = 'rgba(255,255,255,0.88)';
    ctx.font = 'bold 22px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('滑滑清相册 · 本机隐私选片 · 连拍防重防糊', w / 2, 805);
    ctx.fillStyle = 'rgba(255,255,255,0.68)';
    ctx.font = '18px -apple-system, "PingFang SC", sans-serif';
    ctx.fillText('纯本地像素引擎 · 0 字节云端上传 · 守护每一份珍贵回忆', w / 2, 845);

    var link = document.createElement('a');
    link.download = 'SwipePurge-手机瘦身战报-' + getTodayKey() + '.png';
    link.href = c.toDataURL('image/png');
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    showToast('高清战报卡 PNG 已保存');
  }

  /* ==========================================================================
     Commercialization Paywall Modal (¥28 One-Time Buyout Lifetime Pro)
     ========================================================================== */
  function openPaywallModal(customReason) {
    if (state.isPro) {
      dom.paywallReasonText.textContent =
        '您已激活「滑滑清相册 Pro 终身买断版」，永久享有无限张数极速清理权益！';
      dom.btnUnlockProNow.querySelector('span').textContent = '已永久解锁终身 Pro 权益';
      dom.btnClaimFreeBonus.classList.add('hidden');
      dom.btnResetProDemo.classList.remove('hidden');
    } else {
      dom.paywallReasonText.textContent =
        customReason ||
        '今日剩余免费额度 ' +
          state.dailyQuota.remaining +
          '/' +
          FREE_DAILY_LIMIT +
          ' 张 · 一次买断 ¥28 永久告别订阅套路！';
      dom.btnUnlockProNow.querySelector('span').textContent =
        '立即 ¥28 一次买断解锁终身版（演示激活）';
      dom.btnClaimFreeBonus.classList.toggle('hidden', !!state.dailyQuota.bonusClaimed);
      dom.btnResetProDemo.classList.add('hidden');
    }
    dom.paywallModal.classList.remove('hidden');
  }

  function unlockLifetimeProDemo() {
    if (state.isPro) {
      dom.paywallModal.classList.add('hidden');
      return;
    }
    var btnSpan = dom.btnUnlockProNow.querySelector('span');
    btnSpan.textContent = '正在验证本机买断授权...';
    dom.btnUnlockProNow.disabled = true;

    setTimeout(function () {
      state.isPro = true;
      savePersistedMeta();
      if (window.MatrixSDK) {
        try {
          localStorage.setItem('mfsdk_pro_03-swipe-clean', '1');
          window.MatrixSDK._updateFabLabel && window.MatrixSDK._updateFabLabel();
          window.MatrixSDK.track('purchase_converted', { plan: 'lifetime_28' });
        } catch (e) {}
      }
      dom.btnUnlockProNow.disabled = false;
      dom.paywallModal.classList.add('hidden');
      window.SwipePurgeAudio.playSwipeUp();
      showToast('已成功激活 ¥28 终身买断版，无限畅滑已开启！');
      renderAll();
    }, 450);
  }

  /* ==========================================================================
     Inspector Modal (Real CV & EXIF Telemetry)
     ========================================================================== */
  function openInspectorModal(photo) {
    dom.inspectImg.src = photo.src;
    var items = [
      ['照片名称', photo.title],
      ['拍摄月份 / 时间', photo.dateStr],
      ['文件体积 / 分辨率', photo.sizeMB.toFixed(1) + ' MB · ' + photo.exifW + '×' + photo.exifH],
      ['相机 / 来源', photo.camera],
      ['画面相似特征', photo.similarGroupId ? ('连拍同组 · #' + photo.similarGroupIndex) : '独立画面'],
      [
        '画面清晰度',
        photo.cv.isBlurry ? '偏糊（建议清理）' : '清晰'
      ],
      [
        '相似连拍聚类',
        photo.similarGroupId
          ? '组#' + photo.similarGroupIndex + ' · 相似度 ' + photo.similarityPct + '%'
          : '独立画面 (无近似重片)'
      ],
      [
        '画面类型',
        photo.cv.isScreenshot
          ? '屏幕截图'
          : '相机拍摄 (' + photo.cv.aspectRatio + ')'
      ]
    ];

    dom.inspectMetaContent.innerHTML = items
      .map(function (kv) {
        return (
          '<div class="inspect-kv"><span>' +
          escapeHtml(kv[0]) +
          '</span><strong>' +
          escapeHtml(kv[1]) +
          '</strong></div>'
        );
      })
      .join('');

    dom.inspectModal.classList.remove('hidden');
  }

  /* ==========================================================================
     Real Local Multi-Image Importer (100% Client-Side Pixel Analysis)
     ========================================================================== */
  function handleLocalFilesSelected(fileList) {
    if (!fileList || fileList.length === 0) return;

    var files = [];
    for (var i = 0; i < fileList.length; i++) {
      if (fileList[i].type && fileList[i].type.indexOf('image/') === 0) {
        files.push(fileList[i]);
      } else if (/\.(jpe?g|png|webp|gif|bmp|heic|avif)$/i.test(fileList[i].name)) {
        files.push(fileList[i]);
      }
    }

    if (files.length === 0) {
      showToast('请选择有效的图片文件');
      return;
    }

    // Revoke previous local ObjectURLs to prevent memory leaks
    state.localPhotos.forEach(function (lp) {
      if (lp.objectUrl) {
        try {
          URL.revokeObjectURL(lp.objectUrl);
        } catch (e) {}
      }
    });

    dom.cvLoadingOverlay.classList.remove('hidden');
    dom.cvLoadingTitle.textContent = '正在端侧扫描 ' + files.length + ' 张真机照片...';
    dom.cvProgressInner.style.width = '4%';

    var imported = [];
    var idx = 0;

    function processNext() {
      if (idx >= files.length) {
        // Cluster all imported photos by 64-bit dHash Hamming distance!
        window.SwipePurgeCV.clusterSimilarPhotos(imported);

        state.localPhotos = imported;
        state.albumSource = 'local';
        state.selectedMonth = 'ALL';
        state.currentMode = 'month';
        state.undoStack = [];
        state.sessionPurgedMB = 0;

        dom.cvLoadingOverlay.classList.add('hidden');
        updateSpaceCounter(0);
        renderAll();

        var simCount = imported.filter(function (p) {
          return !!p.similarGroupId;
        }).length;
        var blurCount = imported.filter(function (p) {
          return p.cv.isBlurry;
        }).length;
        var scrCount = imported.filter(function (p) {
          return p.cv.isScreenshot;
        }).length;

        showToast(
          '已导入 ' +
            imported.length +
            ' 张：揪出相似 ' +
            simCount +
            ' · 模糊 ' +
            blurCount +
            ' · 截图 ' +
            scrCount
        );
        return;
      }

      var file = files[idx];
      var pct = Math.round(((idx + 1) / files.length) * 100);
      dom.cvProgressInner.style.width = pct + '%';
      dom.cvLoadingDesc.textContent =
        '第 ' + (idx + 1) + ' / ' + files.length + ' 张 · 0字节上传纯本地计算中';

      var objUrl = URL.createObjectURL(file);
      var img = new Image();

      img.onload = function () {
        var dt = new Date(file.lastModified || Date.now());
        var monthStr = dt.getFullYear() + '年' + String(dt.getMonth() + 1).padStart(2, '0') + '月';
        var fullDate =
          dt.getFullYear() +
          '-' +
          String(dt.getMonth() + 1).padStart(2, '0') +
          '-' +
          String(dt.getDate()).padStart(2, '0') +
          ' ' +
          String(dt.getHours()).padStart(2, '0') +
          ':' +
          String(dt.getMinutes()).padStart(2, '0');

        var sizeMB = Math.max(0.1, Math.round((file.size / (1024 * 1024)) * 10) / 10);
        var cvMetrics = window.SwipePurgeCV.analyzeSingleImage(
          img,
          img.naturalWidth,
          img.naturalHeight
        );

        imported.push({
          id: 'local_' + Date.now() + '_' + idx,
          source: 'local',
          title: file.name,
          month: monthStr,
          dateStr: fullDate,
          sizeMB: sizeMB,
          exifW: img.naturalWidth || 1080,
          exifH: img.naturalHeight || 1440,
          camera: '真机本地原图 · 离线保护',
          src: objUrl,
          objectUrl: objUrl,
          status: 'pending',
          trashSelected: true,
          cv: cvMetrics
        });

        idx++;
        setTimeout(processNext, 8);
      };

      img.onerror = function () {
        URL.revokeObjectURL(objUrl);
        idx++;
        setTimeout(processNext, 4);
      };

      img.src = objUrl;
    }

    processNext();
  }

  function resetOrSwitchToDemo(resetDemoProgress) {
    if (resetDemoProgress) {
      try {
        localStorage.removeItem(LS_KEYS.DEMO_STATE);
      } catch (e) {}
      state.demoPhotos.forEach(function (p) {
        p.status = 'pending';
        p.trashSelected = true;
      });
      state.sessionPurgedMB = 0;
    }
    state.albumSource = 'demo';
    state.selectedMonth = 'ALL';
    state.currentMode = 'month';
    state.undoStack = [];
    updateSpaceCounter(0);
    renderAll();
    showToast(resetDemoProgress ? '已重置全部 30 张演示相册状态' : '已切换至内置演示相册');
  }

  /* ==========================================================================
     Master View Switcher & Utilities
     ========================================================================== */
  function switchMode(newMode) {
    state.currentMode = newMode;
    renderAll();
  }

  function renderAll() {
    refreshHeaderAndTabs();

    if (state.currentMode === 'trash') {
      dom.swipeStage.classList.add('hidden');
      dom.bottomDock.classList.add('hidden');
      dom.trashView.classList.remove('hidden');
      renderTrashView();
    } else {
      dom.trashView.classList.add('hidden');
      dom.swipeStage.classList.remove('hidden');
      dom.bottomDock.classList.remove('hidden');
      renderDeck();
    }
  }

  var toastTimer = null;
  function showToast(msg) {
    dom.toastMsg.textContent = msg;
    dom.toastMsg.onclick = null;
    dom.toastMsg.style.pointerEvents = 'none';
    dom.toastMsg.style.cursor = 'default';
    dom.toastMsg.classList.remove('hidden');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      dom.toastMsg.classList.add('hidden');
    }, 2100);
  }

  function showUndoToast(msg) {
    dom.toastMsg.textContent = msg;
    dom.toastMsg.style.pointerEvents = 'auto';
    dom.toastMsg.style.cursor = 'pointer';
    dom.toastMsg.onclick = function () {
      dom.toastMsg.classList.add('hidden');
      dom.toastMsg.onclick = null;
      handleUndo();
    };
    dom.toastMsg.classList.remove('hidden');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      dom.toastMsg.classList.add('hidden');
      dom.toastMsg.onclick = null;
    }, 2200);
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function anyModalOpen() {
    return (
      !dom.reportModal.classList.contains('hidden') ||
      !dom.paywallModal.classList.contains('hidden') ||
      !dom.inspectModal.classList.contains('hidden')
    );
  }

  /* ==========================================================================
     Event Bindings & App Initialization
     ========================================================================== */
  function cacheDom() {
    dom.fxCanvas = document.getElementById('fxCanvas');
    dom.btnSoundToggle = document.getElementById('btnSoundToggle');
    dom.soundIcon = document.getElementById('soundIcon');
    dom.btnOpenPaywall = document.getElementById('btnOpenPaywall');
    dom.proBadgeText = document.getElementById('proBadgeText');
    dom.spaceMetricBox = document.getElementById('spaceMetricBox');
    dom.quotaPill = document.getElementById('quotaPill');
    dom.spaceFreedValue = document.getElementById('spaceFreedValue');
    dom.spaceFreedUnit = document.getElementById('spaceFreedUnit');
    dom.spaceDeltaPop = document.getElementById('spaceDeltaPop');
    dom.localFileInput = document.getElementById('localFileInput');
    dom.btnQuickTrash = document.getElementById('btnQuickTrash');
    dom.trashQuickCount = document.getElementById('trashQuickCount');

    dom.modeTabs = document.getElementById('modeTabs');
    dom.countMonth = document.getElementById('countMonth');
    dom.countSimilar = document.getElementById('countSimilar');
    dom.countScreenshot = document.getElementById('countScreenshot');
    dom.countBlurry = document.getElementById('countBlurry');
    dom.countTrash = document.getElementById('countTrash');

    dom.contextBar = document.getElementById('contextBar');
    dom.progressFill = document.getElementById('progressFill');
    dom.progressLabel = document.getElementById('progressLabel');
    dom.sourceTag = document.getElementById('sourceTag');

    dom.cvLoadingOverlay = document.getElementById('cvLoadingOverlay');
    dom.cvLoadingTitle = document.getElementById('cvLoadingTitle');
    dom.cvLoadingDesc = document.getElementById('cvLoadingDesc');
    dom.cvProgressInner = document.getElementById('cvProgressInner');

    dom.swipeStage = document.getElementById('swipeStage');
    dom.cardStack = document.getElementById('cardStack');
    dom.deckEmptyState = document.getElementById('deckEmptyState');
    dom.emptyIcon = document.getElementById('emptyIcon');
    dom.emptyTitle = document.getElementById('emptyTitle');
    dom.emptyDesc = document.getElementById('emptyDesc');
    dom.emptyCtaGroup = document.getElementById('emptyCtaGroup');

    dom.trashView = document.getElementById('trashView');
    dom.trashGrid = document.getElementById('trashGrid');
    dom.trashEmptyBox = document.getElementById('trashEmptyBox');
    dom.trashFooterBar = document.getElementById('trashFooterBar');
    dom.trashCheckedSummary = document.getElementById('trashCheckedSummary');
    dom.trashCheckedSize = document.getElementById('trashCheckedSize');
    dom.btnTrashToggleAll = document.getElementById('btnTrashToggleAll');
    dom.btnTrashRestoreUnchecked = document.getElementById('btnTrashRestoreUnchecked');
    dom.btnBackToSwipe = document.getElementById('btnBackToSwipe');
    dom.btnPurgeConfirm = document.getElementById('btnPurgeConfirm');

    dom.bottomDock = document.getElementById('bottomDock');
    dom.btnUndo = document.getElementById('btnUndo');
    dom.btnSwipeLeft = document.getElementById('btnSwipeLeft');
    dom.btnSwipeUp = document.getElementById('btnSwipeUp');
    dom.btnSwipeRight = document.getElementById('btnSwipeRight');

    dom.reportModal = document.getElementById('reportModal');
    dom.reportDateStr = document.getElementById('reportDateStr');
    dom.reportHeroSpace = document.getElementById('reportHeroSpace');
    dom.reportVideoEquiv = document.getElementById('reportVideoEquiv');
    dom.reportReviewedCount = document.getElementById('reportReviewedCount');
    dom.reportPurgedCount = document.getElementById('reportPurgedCount');
    dom.reportStarredCount = document.getElementById('reportStarredCount');
    dom.reportLocalNote = document.getElementById('reportLocalNote');
    dom.btnDownloadPoster = document.getElementById('btnDownloadPoster');
    dom.btnCloseReport = document.getElementById('btnCloseReport');

    dom.paywallModal = document.getElementById('paywallModal');
    dom.paywallReasonText = document.getElementById('paywallReasonText');
    dom.btnClosePaywall = document.getElementById('btnClosePaywall');
    dom.btnUnlockProNow = document.getElementById('btnUnlockProNow');
    dom.btnClaimFreeBonus = document.getElementById('btnClaimFreeBonus');
    dom.btnResetProDemo = document.getElementById('btnResetProDemo');

    dom.inspectModal = document.getElementById('inspectModal');
    dom.btnCloseInspect = document.getElementById('btnCloseInspect');
    dom.inspectImg = document.getElementById('inspectImg');
    dom.inspectMetaContent = document.getElementById('inspectMetaContent');

    dom.toastMsg = document.getElementById('toastMsg');
  }

  function bindEvents() {
    // Sound toggle
    dom.btnSoundToggle.addEventListener('click', function () {
      var next = !window.SwipePurgeAudio.isSoundEnabled();
      window.SwipePurgeAudio.setSoundEnabled(next);
      dom.soundIcon.innerHTML = next ? SVG_SOUND_ON : SVG_SOUND_OFF;
      if (next) window.SwipePurgeAudio.playSwipeRight();
      showToast(next ? '音效已开启' : '音效已静音');
    });

    // Paywall triggers
    dom.btnOpenPaywall.addEventListener('click', function () {
      openPaywallModal();
    });
    dom.quotaPill.addEventListener('click', function () {
      openPaywallModal();
    });
    dom.btnClosePaywall.addEventListener('click', function () {
      dom.paywallModal.classList.add('hidden');
    });
    dom.btnUnlockProNow.addEventListener('click', unlockLifetimeProDemo);
    dom.btnClaimFreeBonus.addEventListener('click', function () {
      state.dailyQuota.remaining += 15;
      state.dailyQuota.bonusClaimed = true;
      savePersistedMeta();
      dom.paywallModal.classList.add('hidden');
      window.SwipePurgeAudio.playSwipeRight();
      showToast('已获赠 +15 张今日免费清理额度');
      renderAll();
    });
    dom.btnResetProDemo.addEventListener('click', function () {
      state.isPro = false;
      state.dailyQuota.remaining = 5;
      state.dailyQuota.bonusClaimed = false;
      savePersistedMeta();
      dom.paywallModal.classList.add('hidden');
      showToast('已切回免费版（剩余 5 张额度可测弹窗）');
      renderAll();
    });

    // Local File Input
    dom.localFileInput.addEventListener('change', function (e) {
      handleLocalFilesSelected(e.target.files);
      e.target.value = '';
    });

    // Source Tag Click (Switch back to demo or reset demo)
    dom.sourceTag.addEventListener('click', function () {
      if (state.albumSource === 'local') {
        resetOrSwitchToDemo(false);
      } else {
        resetOrSwitchToDemo(true);
      }
    });

    // Quick Trash Button & Mode Tabs
    dom.btnQuickTrash.addEventListener('click', function () {
      switchMode(state.currentMode === 'trash' ? 'month' : 'trash');
    });

    dom.modeTabs.addEventListener('click', function (e) {
      var btn = e.target.closest('.mode-tab');
      if (!btn) return;
      switchMode(btn.getAttribute('data-mode'));
    });

    // Dock Buttons
    dom.btnUndo.addEventListener('click', handleUndo);
    dom.btnSwipeLeft.addEventListener('click', function () {
      triggerCardAction('trash');
    });
    dom.btnSwipeUp.addEventListener('click', function () {
      triggerCardAction('star');
    });
    dom.btnSwipeRight.addEventListener('click', function () {
      triggerCardAction('keep');
    });

    // Trash Secondary Confirmation Actions
    dom.btnBackToSwipe.addEventListener('click', function () {
      switchMode('month');
    });
    dom.btnTrashToggleAll.addEventListener('click', function () {
      var trash = getTrashPhotos();
      var allSelected = trash.every(function (p) {
        return p.trashSelected;
      });
      trash.forEach(function (p) {
        p.trashSelected = !allSelected;
      });
      saveDemoPhotoStates();
      renderTrashView();
    });
    dom.btnTrashRestoreUnchecked.addEventListener('click', function () {
      var trash = getTrashPhotos();
      var unchecked = trash.filter(function (p) {
        return !p.trashSelected;
      });
      if (unchecked.length === 0) {
        showToast('请先点击缩略图取消勾选您想恢复的照片');
        return;
      }
      var restoredMB = 0;
      unchecked.forEach(function (p) {
        p.status = 'kept';
        p.trashSelected = true;
        restoredMB += p.sizeMB;
      });
      saveDemoPhotoStates();
      window.SwipePurgeAudio.playUndo();
      updateSpaceCounter(-restoredMB);
      showToast('↩️ 已恢复保留 ' + unchecked.length + ' 张未勾选照片');
      renderAll();
    });
    dom.btnPurgeConfirm.addEventListener('click', executePermanentPurge);

    // Report Modal & Inspector Modal close
    dom.btnDownloadPoster.addEventListener('click', downloadBattlePosterPNG);
    dom.btnCloseReport.addEventListener('click', function () {
      dom.reportModal.classList.add('hidden');
      if (getTrashPhotos().length === 0) switchMode('month');
    });
    dom.btnCloseInspect.addEventListener('click', function () {
      dom.inspectModal.classList.add('hidden');
    });

    // Close modals on backdrop click
    [dom.reportModal, dom.paywallModal, dom.inspectModal].forEach(function (modal) {
      modal.addEventListener('click', function (e) {
        if (e.target === modal) modal.classList.add('hidden');
      });
    });

    // Keyboard Shortcuts (← Delete, → Keep, ↑ Star, Z/Backspace Undo, Esc Close Modal)
    window.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') {
        dom.reportModal.classList.add('hidden');
        dom.paywallModal.classList.add('hidden');
        dom.inspectModal.classList.add('hidden');
        return;
      }
      if (anyModalOpen() || state.currentMode === 'trash') return;
      if (e.target && /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)) return;

      if (e.key === 'ArrowLeft') {
        e.preventDefault();
        triggerCardAction('trash');
      } else if (e.key === 'ArrowRight') {
        e.preventDefault();
        triggerCardAction('keep');
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        triggerCardAction('star');
      } else if (
        e.key === 'Backspace' ||
        e.key === 'z' ||
        e.key === 'Z'
      ) {
        e.preventDefault();
        handleUndo();
      }
    });
  }

  function initMatrixGrowthSDK() {
    if (!window.MatrixSDK) return;
    window.MatrixSDK.init({
      appId: '03-swipe-clean',
      appName: '滑滑清相册 SwipePurge',
      accent: '#3e6a50',
      showFloatingPill: false,
      quizSteps: [
        {
          kicker: 'STEP 1 / 3 · 手机存储爆满焦虑诊断',
          title: '你的手机相册现在囤积了多少张「占内存却懒得翻」的废片？',
          sub: '平均每部 256G 手机里有 38% 空间被相似连拍、糊片和过期截图霸占',
          options: [
            '存储空间常年飘红告警，拍视频或装系统更新都要现删照片',
            '连拍重片、取件码/账单截图成千上万，看着密密麻麻就头疼',
            '相册滑到底要半分钟，真正珍贵的旅行与家人照片全被淹没'
          ]
        },
        {
          kicker: 'STEP 2 / 3 · 清理工具踩坑史归因',
          title: '以前为什么一直没能把手机相册痛痛快快清干净？',
          sub: '工具交互反人类与流氓订阅套路，是阻碍相册瘦身的头号元凶',
          options: [
            '系统相册九宫格太小，点开看清再点删除来回切换手指累',
            '下过清理 App，结果一打开就诱导签约 ¥48/周 自动扣费',
            '担心第三方清理工具偷偷把私密照片上传云端泄露隐私'
          ]
        },
        {
          kicker: 'STEP 3 / 3 · 本机离线 极速瘦身目标',
          title: '像刷探探一样左滑删废片，今天你想先腾出多少空间？',
          sub: '100% 本机离线整理，0 字节上传云端',
          options: [
            '先把成堆的过期截图、付款码和手抖糊片左滑一键移入待删',
            '本机离线归组相似连拍，每组只留最清晰的一张',
            '3 分钟无痛释放好几个 GB，生成可多拍 4K 视频的解压战报'
          ]
        }
      ],
      planA: {
        title: '开启 SwipePurge Pro 3 天无限张数畅滑',
        priceDesc: '3 天内 ¥0 不限张数极速左滑审阅，之后 ¥48/年（彻底告别流氓周订阅）',
        cta: '0 元开启 3 天无限畅滑清理 →'
      },
      planB: {
        title: '反天价周订阅 · ¥28 一次买断终身无限版',
        priceDesc: '仅需 ¥28 一次付清（不到同类 App 一周订阅费）· 永久无限畅滑 + 100%端侧隐私保护',
        cta: '¥28 终身买断永久告别内存焦虑 →'
      },
      onProActivated: function () {
        state.isPro = true;
        savePersistedMeta();
        if (dom.paywallModal) dom.paywallModal.classList.add('hidden');
        if (window.SwipePurgeAudio) window.SwipePurgeAudio.playSwipeUp();
        showToast('已激活滑滑清相册 Pro 终身无限畅滑特权！');
        renderAll();
      }
    });

    if (window.MatrixSDK.isPro() && !state.isPro) {
      state.isPro = true;
      savePersistedMeta();
    }
  }

  function init() {
    cacheDom();
    loadPersistedData();
    initMatrixGrowthSDK();
    bindEvents();

    // Generate 30 procedural smartphone photos & run real pixel CV analysis out-of-the-box!
    state.demoPhotos = window.SwipePurgeDemo.generateDemoAlbum();
    applySavedDemoStates(state.demoPhotos);

    state.displayedMB = 0;
    updateSpaceCounter(0);
    renderAll();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
