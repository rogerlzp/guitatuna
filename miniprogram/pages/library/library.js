const { evaluateChordMatch } = require("../../core/score-engine.js");

const app = getApp();

Page({
  data: {
    keyword: "",
    instFilter: "all",
    noBarreOnly: false,
    commonFilterChords: ["C", "G", "Am", "Em", "Fmaj7", "D", "Dm", "E7", "B7"],
    selectedChords: [],
    selectedChordMap: {},
    filteredSongs: [],
  },

  onShow() {
    this.applyFilters();
  },

  onKeywordInput(e) {
    this.setData({ keyword: e.detail.value || "" }, () => this.applyFilters());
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
    const inst = this.data.instFilter;
    const noBarre = this.data.noBarreOnly;
    const known = this.data.selectedChords;

    let result = allSongs
      .filter((s) => {
        if (inst !== "all" && s.instrument !== inst) return false;
        if (noBarre && s.has_barre && (!s.simplified_chords || !s.simplified_chords.length)) return false;
        if (kw) {
          const hay = `${s.title} ${s.artist} ${(s.tags || []).join(" ")}`.toLowerCase();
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
      // 仅保留覆盖率 >= 50% 的曲目，并把「当前直接能弹」排在最前
      result = result
        .filter((s) => s.matchInfo.coverage >= 0.5)
        .sort((a, b) => b.matchInfo.coverage - a.matchInfo.coverage);
    }

    this.setData({ filteredSongs: result });
  },

  onSyncFromStudio() {
    wx.showLoading({ title: "连接制谱台..." });
    app.syncCatalogFromStudio((err, data) => {
      wx.hideLoading();
      if (err) {
        wx.showToast({
          title: "未检测到本地 8765 制谱服务，已使用内置种子库",
          icon: "none",
          duration: 2600,
        });
        return;
      }
      this.applyFilters();
      wx.showToast({
        title: `已热同步 ${data.songs.length} 首曲谱！`,
        icon: "success",
      });
    });
  },

  openSong(e) {
    const id = e.currentTarget.dataset.id;
    app.globalData.lastPracticedSongId = id;
    wx.navigateTo({ url: `/pages/song/song?id=${id}` });
  },
});
