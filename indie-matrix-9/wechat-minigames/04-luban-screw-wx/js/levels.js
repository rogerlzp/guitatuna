/**
 * 榫卯打螺丝 Screw & Mortise Jam - 520 关版本化关卡加载器 (levels.js)
 * 特性：
 * 1. 加载离线 AI 关卡工厂导出并经求解器全量验证的 level-pack-v1.js（520 关 + 40 张古建知识卡）。
 * 2. 前 3 关为手工精调教学关：层级遮挡 -> 单钉摆动 -> 缓冲孔暂存。
 * 3. 第 4~520 关按锯齿形难度曲线排期，标注「解压 / 普通 / 困难 / 超难」及对应奖励倍率。
 */
(function (global) {
  'use strict';

  var Physics = global.LubanPhysics || (typeof require === 'function' ? require('./physics') : null);
  var LevelPack = global.LubanLevelPack || (typeof require === 'function' ? require('./level-pack-v1') : null);
  var Generator = global.LubanLevelGenerator || (typeof require === 'function' ? require('./level-generator') : null);

  var SCREW_COLORS = [
    { id: 0, key: 'crimson', name: '朱砂红', hex: '#ef4444', light: '#fecaca', dark: '#991b1b', rim: '#7f1d1d', drive: 'cross' },
    { id: 1, key: 'cobalt',  name: '景泰蓝', hex: '#3b82f6', light: '#bfdbfe', dark: '#1d4ed8', rim: '#1e3a8a', drive: 'hex' },
    { id: 2, key: 'jade',    name: '翡翠绿', hex: '#10b981', light: '#a7f3d0', dark: '#047857', rim: '#064e3b', drive: 'star' },
    { id: 3, key: 'amber',   name: '琥珀金', hex: '#f59e0b', light: '#fde68a', dark: '#b45309', rim: '#78350f', drive: 'square' },
    { id: 4, key: 'violet',  name: '紫檀紫', hex: '#a855f7', light: '#e9d5ff', dark: '#6d28d9', rim: '#4c1d95', drive: 'tri' },
    { id: 5, key: 'cyan',    name: '天青色', hex: '#06b6d4', light: '#a5f3fc', dark: '#0e7490', rim: '#164e63', drive: 'torx' },
    { id: 6, key: 'rose',    name: '胭脂粉', hex: '#ec4899', light: '#fbcfe8', dark: '#be185d', rim: '#831843', drive: 'slot' }
  ];

  var LAYER_MATERIALS = [
    { name: '松木案板', kind: 'wood',    fill: 'rgba(194, 154, 98, 0.90)',  edge: '#6A4726', highlight: 'rgba(246, 224, 184, 0.56)', grain: 'rgba(104, 62, 24, 0.22)' },
    { name: '熟铁压条', kind: 'metal',   fill: 'rgba(76, 76, 72, 0.88)',    edge: '#2F2F2C', highlight: 'rgba(218, 214, 204, 0.42)', grain: 'rgba(255, 255, 255, 0.08)' },
    { name: '琥珀花梨', kind: 'wood',    fill: 'rgba(176, 114, 72, 0.88)',  edge: '#6B3419', highlight: 'rgba(244, 208, 178, 0.48)', grain: 'rgba(92, 42, 16, 0.22)' },
    { name: '青灰石板', kind: 'acrylic', fill: 'rgba(112, 128, 136, 0.84)', edge: '#3E4C52', highlight: 'rgba(222, 232, 235, 0.45)', grain: 'rgba(255, 255, 255, 0.14)' },
    { name: '凝脂白榆', kind: 'wood',    fill: 'rgba(216, 198, 162, 0.88)', edge: '#786240', highlight: 'rgba(252, 244, 226, 0.62)', grain: 'rgba(112, 86, 48, 0.18)' },
    { name: '老杉木',   kind: 'wood',    fill: 'rgba(154, 116, 82, 0.88)',  edge: '#5A3C24', highlight: 'rgba(232, 208, 180, 0.46)', grain: 'rgba(76, 46, 22, 0.22)' },
    { name: '青竹夹板', kind: 'wood',    fill: 'rgba(136, 164, 114, 0.86)', edge: '#475D37', highlight: 'rgba(228, 240, 214, 0.50)', grain: 'rgba(62, 86, 44, 0.20)' },
    { name: '沉香乌木', kind: 'wood',    fill: 'rgba(118, 88, 68, 0.90)',   edge: '#3E2A1E', highlight: 'rgba(214, 190, 166, 0.42)', grain: 'rgba(48, 30, 18, 0.26)' }
  ];

  var DIFFICULTY_TIERS = {
    tutorial:   { label: '新手教学', badge: '教学', rewardMul: 1.0,  color: '#34d399' },
    relief:     { label: '解压放松', badge: '解压', rewardMul: 1.0,  color: '#10b981' },
    normal:     { label: '榫卯正关', badge: '',     rewardMul: 1.0,  color: '#fbbf24' },
    hard:       { label: '困难关',   badge: '困难', rewardMul: 1.5,  color: '#f97316' },
    super_hard: { label: '超难关',   badge: '超难', rewardMul: 2.0,  color: '#ef4444' }
  };

  var PACK_VERSION = (LevelPack && LevelPack.packVersion) || '1.0.0';
  var KNOWLEDGE_CARDS = (LevelPack && LevelPack.knowledgeCards) || [];
  var PACK_ENTRIES = (LevelPack && LevelPack.levels) || [];
  var TOTAL_LEVELS = PACK_ENTRIES.length > 0 ? PACK_ENTRIES.length : 50;
  var levelCache = {};

  function getLevelMeta(levelNumber) {
    var lv = Physics.clamp(Math.floor(levelNumber) || 1, 1, TOTAL_LEVELS);
    var entry = PACK_ENTRIES[lv - 1];
    if (!entry) {
      return {
        id: lv,
        tier: lv % 10 === 0 ? 'super_hard' : lv % 5 === 0 ? 'hard' : 'normal',
        title: '第 ' + lv + ' 关',
        cardId: (lv - 1) % Math.max(1, KNOWLEDGE_CARDS.length)
      };
    }
    return {
      id: entry.id,
      tier: entry.tier || 'normal',
      title: entry.title || ('第 ' + lv + ' 关'),
      cardId: entry.cardId,
      predictedFailRate: entry.m ? entry.m[3] : 0
    };
  }

  function getLevelDifficultySpec(levelNumber) {
    var meta = getLevelMeta(levelNumber);
    var tierCfg = DIFFICULTY_TIERS[meta.tier] || DIFFICULTY_TIERS.normal;
    return {
      level: meta.id,
      tier: meta.tier,
      isBoss: meta.tier === 'hard' || meta.tier === 'super_hard',
      isHard: meta.tier === 'hard',
      isSuperHard: meta.tier === 'super_hard',
      isRelief: meta.tier === 'relief',
      rewardMul: tierCfg.rewardMul,
      title: meta.title,
      tierLabel: tierCfg.label,
      tierBadge: tierCfg.badge
    };
  }

  function getLevel(levelNumber) {
    var lv = Physics.clamp(Math.floor(levelNumber) || 1, 1, TOTAL_LEVELS);
    if (!levelCache[lv]) {
      var entry = PACK_ENTRIES[lv - 1];
      var built = null;
      if (entry && Generator && typeof Generator.reconstructLevelFromPackEntry === 'function') {
        built = Generator.reconstructLevelFromPackEntry(entry, KNOWLEDGE_CARDS);
      } else if (Generator) {
        built = lv === 1 ? Generator.buildTutorialLevel1() : lv === 2 ? Generator.buildTutorialLevel2() : Generator.buildTutorialLevel3();
      }
      if (!built) {
        built = Generator.buildTutorialLevel1();
      }
      built.packVersion = PACK_VERSION;
      var tierCfg = DIFFICULTY_TIERS[built.tier] || DIFFICULTY_TIERS.normal;
      built.rewardMul = tierCfg.rewardMul;
      levelCache[lv] = built;
    }
    return JSON.parse(JSON.stringify(levelCache[lv]));
  }

  /**
   * 使用固定步长 physics.js 严格复核指定关卡是否可解
   */
  function verifyLevelSolvable(levelSpec, bufferCapacity) {
    var cap = bufferCapacity || 5;
    if (!levelSpec || levelSpec.screws.length !== levelSpec.boxQueue.length * 3) return false;

    var world = Physics.createPhysicsWorld({ width: 390, playBottom: 595 });
    world.loadLevel(levelSpec);

    var boxIdx = 0;
    var boxFill = 0;
    var buffer = [];

    function settleBoxes() {
      var moved = true;
      while (moved && boxIdx < levelSpec.boxQueue.length) {
        moved = false;
        var want = levelSpec.boxQueue[boxIdx];
        for (var i = 0; i < buffer.length && boxFill < 3; ) {
          if (buffer[i] === want) {
            buffer.splice(i, 1);
            boxFill++;
            moved = true;
          } else {
            i++;
          }
        }
        if (boxFill === 3) {
          boxIdx++;
          boxFill = 0;
          moved = true;
        }
      }
    }

    for (var s = 0; s < levelSpec.solutionOrder.length; s++) {
      var sid = levelSpec.solutionOrder[s];
      world.settleAllSwings();
      var screw = world.screwById[sid];
      if (!screw || screw.state !== 'pinned' || screw.occluded) {
        return false;
      }

      world.detachScrew(sid);
      var col = screw.color;
      if (boxIdx < levelSpec.boxQueue.length && col === levelSpec.boxQueue[boxIdx]) {
        boxFill++;
        if (boxFill === 3) {
          boxIdx++;
          boxFill = 0;
          settleBoxes();
        }
      } else {
        buffer.push(col);
        settleBoxes();
        if (buffer.length >= cap) {
          return false;
        }
      }
      world.settleAllSwings();
    }

    settleBoxes();
    return boxIdx === levelSpec.boxQueue.length && buffer.length === 0;
  }

  var exported = {
    PACK_VERSION: PACK_VERSION,
    TOTAL_LEVELS: TOTAL_LEVELS,
    SCREW_COLORS: SCREW_COLORS,
    LAYER_MATERIALS: LAYER_MATERIALS,
    DIFFICULTY_TIERS: DIFFICULTY_TIERS,
    KNOWLEDGE_CARDS: KNOWLEDGE_CARDS,
    getLevel: getLevel,
    getLevelMeta: getLevelMeta,
    getLevelDifficultySpec: getLevelDifficultySpec,
    verifyLevelSolvable: verifyLevelSolvable
  };

  global.LubanLevels = exported;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = exported;
  }
})(typeof window !== 'undefined' ? window : globalThis);
