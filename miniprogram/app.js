const seedCatalog = require("./data/seed-catalog.js");
const { GuitarAudioSynth } = require("./core/audio-synth.js");

App({
  globalData: {
    studioApiUrl: "http://127.0.0.1:8765",
    catalog: {
      tunings: seedCatalog.tunings || [],
      chords: seedCatalog.chords || [],
      songs: seedCatalog.songs || [],
    },
    currentTuningId: "guitar_standard",
    pendingTuningId: null,
    lastPracticedSongId: "song_songbie_c",
    synth: null,
  },

  onLaunch() {
    this.globalData.synth = new GuitarAudioSynth();
    // 读取本地缓存的热更新曲库（若曾经与 Web 制谱工作台同步过）
    try {
      const cachedSongs = wx.getStorageSync("gt_synced_songs");
      if (Array.isArray(cachedSongs) && cachedSongs.length > 0) {
        this.globalData.catalog.songs = cachedSongs;
      }
    } catch (e) {
      // 忽略读取异常，使用内置种子库
    }
  },

  /**
   * 从本地运行的 Web 制谱工作台 (FastAPI: 8765) 一键热拉取最新 AI 扒谱与精编曲库
   */
  syncCatalogFromStudio(callback) {
    const url = `${this.globalData.studioApiUrl}/api/catalog`;
    wx.request({
      url,
      method: "GET",
      timeout: 5000,
      success: (res) => {
        if (res.statusCode === 200 && res.data && Array.isArray(res.data.songs)) {
          this.globalData.catalog.songs = res.data.songs;
          if (Array.isArray(res.data.tunings) && res.data.tunings.length) {
            this.globalData.catalog.tunings = res.data.tunings;
          }
          if (Array.isArray(res.data.chords) && res.data.chords.length) {
            this.globalData.catalog.chords = res.data.chords;
          }
          try {
            wx.setStorageSync("gt_synced_songs", res.data.songs);
          } catch (e) {}
          if (callback) callback(null, res.data);
        } else if (callback) {
          callback(new Error("接口返回格式异常"));
        }
      },
      fail: (err) => {
        if (callback) callback(err);
      },
    });
  },
});
