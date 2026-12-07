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
    lastPracticedSongId: "pd_canon_full",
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

  /**
   * 增量曲包 OTA：获取曲包元数据索引（解除 2MB 主包体积限制）
   */
  fetchCatalogPackMeta(callback) {
    wx.request({
      url: `${this.globalData.studioApiUrl}/api/catalog/pack/meta`,
      method: "GET",
      timeout: 5000,
      success: (res) => {
        if (res.statusCode === 200 && res.data && Array.isArray(res.data.packs)) {
          if (callback) callback(null, res.data);
        } else if (callback) {
          callback(new Error("曲包元数据返回格式异常"));
        }
      },
      fail: (err) => {
        if (callback) callback(err);
      },
    });
  },

  /**
   * 按需下载单个增量曲包并合入本地缓存
   */
  syncCatalogPackFromStudio(packId, callback) {
    wx.request({
      url: `${this.globalData.studioApiUrl}/api/catalog/pack/${packId}`,
      method: "GET",
      timeout: 8000,
      success: (res) => {
        if (res.statusCode === 200 && res.data && Array.isArray(res.data.songs)) {
          const existing = this.globalData.catalog.songs || [];
          const byId = {};
          existing.forEach((s) => { byId[s.id] = s; });
          res.data.songs.forEach((s) => { byId[s.id] = s; });
          const merged = Object.values(byId);
          this.globalData.catalog.songs = merged;
          try {
            wx.setStorageSync("gt_synced_songs", merged);
            wx.setStorageSync("gt_ota_packs_v1", {
              ...(wx.getStorageSync("gt_ota_packs_v1") || {}),
              [packId]: res.data.sha256 || "",
            });
          } catch (e) {}
          if (callback) callback(null, res.data);
        } else if (callback) {
          callback(new Error("增量曲包下载失败"));
        }
      },
      fail: (err) => {
        if (callback) callback(err);
      },
    });
  },
});
