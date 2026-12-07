const { evaluateChordMatch, parsePastedWebTabToSong } = require("../../core/score-engine.js");

const app = getApp();

Page({
  data: {
    keyword: "",
    catFilter: "全部",
    categories: [
      "全部",
      "经典金曲",
      "欧美经典",
      "古典指弹",
      "尤克里里专区",
      "我的导入",
    ],
    instFilter: "all",
    noBarreOnly: false,
    commonFilterChords: ["C", "G", "Am", "Em", "Fmaj7", "D", "Dm", "Cadd9", "Em7"],
    selectedChords: [],
    selectedChordMap: {},
    filteredSongs: [],

    showImportModal: false,
    impTitle: "",
    impArtist: "",
    impText: "",
  },

  onLoad() {
    try {
      const userImported = wx.getStorageSync("gt_user_imported_songs") || [];
      if (Array.isArray(userImported) && userImported.length) {
        const existingIds = new Set((app.globalData.catalog.songs || []).map((s) => s.id));
        userImported.forEach((u) => {
          if (!existingIds.has(u.id)) app.globalData.catalog.songs.unshift(u);
        });
      }
    } catch (e) {}
  },

  onShow() {
    this.applyFilters();
  },

  onKeywordInput(e) {
    this.setData({ keyword: e.detail.value || "" }, () => this.applyFilters());
  },

  setCatFilter(e) {
    this.setData({ catFilter: e.currentTarget.dataset.cat }, () => this.applyFilters());
  },

  setInstFilter(e) {
    this.setData({ instFilter: e.currentTarget.dataset.inst }, () => this.applyFilters());
  },

  toggleNoBarre() {
    this.setData({ noBarreOnly: !this.data.noBarreOnly }, () => this.applyFilters());
  },

  toggleFilterChord(e) {
    const ch = e.currentTarget.dataset.chord;
    const list = [...this.data.selectedChords];
    const idx = list.indexOf(ch);
    if (idx >= 0) list.splice(idx, 1);
    else list.push(ch);

    const map = {};
    list.forEach((c) => {
      map[c] = true;
    });
    if (app.globalData.synth && idx < 0) {
      const chordObj = (app.globalData.catalog.chords || []).find((x) => x.symbol === ch);
      if (chordObj) app.globalData.synth.strumMidiArray(chordObj.midi_notes, 0.24);
    }
    this.setData({ selectedChords: list, selectedChordMap: map }, () => this.applyFilters());
  },

  clearSelectedChords() {
    this.setData({ selectedChords: [], selectedChordMap: {} }, () => this.applyFilters());
  },

  applyFilters() {
    const allSongs = app.globalData.catalog.songs || [];
    const kw = this.data.keyword.trim().toLowerCase();
    const cat = this.data.catFilter;
    const inst = this.data.instFilter;
    const noBarre = this.data.noBarreOnly;
    const known = this.data.selectedChords;

    let result = allSongs
      .filter((s) => {
        if (cat !== "全部" && s.category !== cat) return false;
        if (inst !== "all" && s.instrument !== inst) return false;
        if (noBarre && s.has_barre && (!s.simplified_chords || !s.simplified_chords.length)) return false;
        if (kw) {
          const hay = `${s.title} ${s.artist} ${s.category || ""} ${(s.tags || []).join(" ")}`.toLowerCase();
          if (!hay.includes(kw)) return false;
        }
        return true;
      })
      .map((s) => {
        const matchInfo = evaluateChordMatch(s, known, true);
        return {
          ...s,
          matchInfo: {
            ...matchInfo,
            missingText: matchInfo.missingChords.join(", "),
          },
        };
      });

    if (known.length > 0) {
      result = result
        .filter((s) => s.matchInfo.coverage >= 0.5)
        .sort((a, b) => b.matchInfo.coverage - a.matchInfo.coverage);
    }

    this.setData({ filteredSongs: result });
  },

  syncIncrementalPack(e) {
    const packId = (e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.packId) || "pack_starter_core";
    if (!app.syncCatalogPackFromStudio) return;
    wx.showLoading({ title: "拉取曲包中..." });
    app.syncCatalogPackFromStudio(packId, (err, data) => {
      wx.hideLoading();
      if (err) {
        wx.showToast({ title: "曲包同步失败", icon: "none" });
        return;
      }
      this.applyFilters();
      wx.showToast({ title: `已更新 ${(data && data.song_count) || 0} 首曲目`, icon: "success" });
    });
  },
  },

  openImportModal() {
    this.setData({ showImportModal: true });
  },

  closeImportModal() {
    this.setData({ showImportModal: false });
  },

  onImpTitle(e) {
    this.setData({ impTitle: e.detail.value });
  },

  onImpArtist(e) {
    this.setData({ impArtist: e.detail.value });
  },

  onImpText(e) {
    this.setData({ impText: e.detail.value });
  },

  fillSampleWebTab() {
    this.setData({
      impTitle: "我的自导弹唱谱 (示例)",
      impArtist: "本地一键导谱",
      impText:
        "Capo: 2\n选调: G  速度: 72\nEm7      Cadd9      G          D\n把你在网上找到的双行文本吉他谱粘贴进来\nEm7      Cadd9      G          D\n系统自动对齐和弦与汉字并配好四轨伴奏",
    });
  },

  confirmImportWebTab() {
    if (!this.data.impText.trim()) {
      wx.showToast({ title: "请先粘贴曲谱内容", icon: "none" });
      return;
    }
    const song = parsePastedWebTabToSong(
      this.data.impText,
      this.data.impTitle || "我的导入新谱",
      this.data.impArtist || "本地导入"
    );
    app.globalData.catalog.songs.unshift(song);
    try {
      const saved = wx.getStorageSync("gt_user_imported_songs") || [];
      saved.unshift(song);
      wx.setStorageSync("gt_user_imported_songs", saved);
    } catch (e) {}

    this.setData({ showImportModal: false, catFilter: "全部", impText: "" }, () => {
      this.applyFilters();
      wx.navigateTo({ url: `/pages/song/song?id=${song.id}` });
    });
  },

  onSyncFromStudio() {
    wx.showLoading({ title: "连接制谱台..." });
    app.syncCatalogFromStudio((err, data) => {
      wx.hideLoading();
      if (err) {
        wx.showToast({
          title: "当前使用内置公版曲库",
          icon: "none",
          duration: 2400,
        });
        return;
      }
      this.applyFilters();
      wx.showToast({ title: `已热同步 ${data.songs.length} 首曲谱`, icon: "success" });
    });
  },

  openSong(e) {
    const id = e.currentTarget.dataset.id;
    app.globalData.lastPracticedSongId = id;
    wx.navigateTo({ url: `/pages/song/song?id=${id}` });
  },
});
