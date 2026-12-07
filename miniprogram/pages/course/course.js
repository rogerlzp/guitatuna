const app = getApp();

const CURRICULUM = [
  {
    day: 1,
    title: "Day 1 · 调准第一把琴 & 认识空弦音",
    subtitle: "掌握 6 弦 E2 到 1 弦 E4 标准音高，建立正确持琴手型",
    tip: "左手拇指轻靠琴颈后方中线，切勿死握琴颈；先去调音台把 6 根弦调成绿色锁定！",
    chords: ["Em"],
    songId: null,
  },
  {
    day: 2,
    title: "Day 2 · 两指神仙和弦 Em 与 Am 切换",
    subtitle: "无需横按，仅用中指和无名指保留指法完成第一次和声连接",
    tip: "按 Em (022000) 换 Am (X02210) 时，中指无名指整体下移一根弦并补上食指即可！",
    chords: ["Em", "Am"],
    songId: "pd_kangdingqingge",
  },
  {
    day: 3,
    title: "Day 3 · 攻克国民和弦 C 与 G 转换",
    subtitle: "立起指尖第一关节，彻底告别高音 1 弦被食指肚碰哑闷音",
    tip: "按好 C 和弦后逐根拨响 5~1 弦自检；若 1 弦闷死，左手手腕略向前送留出空隙！",
    chords: ["C", "G"],
    songId: "pd_ode_to_joy",
  },
  {
    day: 4,
    title: "Day 4 · 免大横按秘籍：用 Fmaj7 攻克 F",
    subtitle: "学会阶梯式 Fmaj7 指法，解锁 80% 华语流行 C 调金曲",
    tip: "食指 2弦1品、中指 3弦2品、无名指 4弦3品，1弦空弦自然发声，温暖通透！",
    chords: ["C", "Am", "Fmaj7", "G"],
    songId: "pd_songbie",
  },
  {
    day: 5,
    title: "Day 5 · 民谣黄金四拍扫弦『下-下上-上下上』",
    subtitle: "手腕松弛摆动，建立稳定的强弱切分律动感",
    tip: "口念『下 - 下上 - 空上 - 下上』，用《绿袖子》练稳切分律动！",
    chords: ["Am", "G", "C", "Em"],
    songId: "pd_greensleeves",
  },
  {
    day: 6,
    title: "Day 6 · 右手 53231323 经典抒情分解",
    subtitle: "拇指管低音根音，食/中/无名指各管 3/2/1 弦",
    tip: "右手各司其职不低头找弦，把《斯卡布罗集市》弹出颗粒感！",
    chords: ["Am", "C", "G", "Em"],
    songId: "pd_scarborough_fair",
  },
  {
    day: 7,
    title: "Day 7 · 毕业公演：完整跟弹通关《卡农 Canon in D》",
    subtitle: "变调夹 2 品，用开放和弦拿下古典指弹代表作！",
    tip: "开启『四轨伴奏』静音原曲吉他轨，由你担任主吉他手完成全曲演出！",
    chords: ["C", "G", "Am", "Em", "Fmaj7"],
    songId: "pd_canon_full",
  },
];

Page({
  data: {
    days: CURRICULUM,
    selectedDay: 1,
    activeStage: CURRICULUM[0],
    doneMap: { 1: true },
    doneCount: 1,
    hwInput: "",
    teacherIdx: 0,
    teacherSongTitle: "卡农 Canon in D",
  },

  onLoad() {
    const saved = wx.getStorageSync("gt_mp_course_done") || { 1: true };
    const songs = app.globalData.catalog.songs || [];
    this.setData({
      doneMap: saved,
      doneCount: Object.keys(saved).filter((k) => saved[k]).length,
      teacherSongTitle: songs[0] ? songs[0].title : "卡农 Canon in D",
    });
  },

  selectDay(e) {
    const d = Number(e.currentTarget.dataset.day);
    const st = CURRICULUM.find((x) => x.day === d) || CURRICULUM[0];
    this.setData({ selectedDay: d, activeStage: st });
  },

  playChord(e) {
    const sym = e.currentTarget.dataset.chord;
    const found = (app.globalData.catalog.chords || []).find((c) => c.symbol === sym);
    if (found && app.globalData.synth) {
      app.globalData.synth.strumMidiArray(found.midi_notes, 0.3);
    }
  },

  toggleStageDone() {
    const d = this.data.selectedDay;
    const map = { ...this.data.doneMap, [d]: !this.data.doneMap[d] };
    wx.setStorageSync("gt_mp_course_done", map);
    if (map[d] && app.globalData.synth) app.globalData.synth.playSuccessChime();
    this.setData({
      doneMap: map,
      doneCount: Object.keys(map).filter((k) => map[k]).length,
    });
  },

  goStagePractice() {
    const st = this.data.activeStage;
    if (!st.songId) {
      wx.switchTab({ url: "/pages/tuner/tuner" });
    } else {
      wx.navigateTo({ url: `/pages/song/song?id=${st.songId}` });
    }
  },

  onHwInput(e) {
    this.setData({ hwInput: e.detail.value });
  },

  nextTeacherSong() {
    const songs = app.globalData.catalog.songs || [];
    if (!songs.length) return;
    const next = (this.data.teacherIdx + 1) % songs.length;
    this.setData({ teacherIdx: next, teacherSongTitle: songs[next].title });
  },

  generateTeacherCode() {
    const songs = app.globalData.catalog.songs || [];
    const s = songs[this.data.teacherIdx] || songs[0];
    if (!s) return;
    const token = `【GuitaTuna练琴作业】曲目：《${s.title}》 口令👉 GT3#${s.id} 👈 复制打开即可直达慢练！`;
    this.setData({ hwInput: token });
    wx.setClipboardData({ data: token });
  },

  claimHomework() {
    const txt = this.data.hwInput || "";
    const mHash = txt.match(/GT3#([A-Za-z0-9_-]+)/);
    if (mHash) {
      wx.navigateTo({ url: `/pages/song/song?id=${mHash[1]}` });
      return;
    }
    wx.showToast({ title: "请先点下方生成或粘贴有效 GT3 口令", icon: "none" });
  },

  onShareAppMessage() {
    return {
      title: `🏆 我已完成 GuitaTuna 7天吉他闯关 ${this.data.doneCount}/7 关！一起来弹第一首歌`,
      path: "/pages/course/course",
    };
  },
});
