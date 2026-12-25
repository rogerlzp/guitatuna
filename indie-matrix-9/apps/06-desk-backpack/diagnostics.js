(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory(require("./catalog.js"), require("./sim-engine.js"));
  } else {
    root.DeskDiagnostics = factory(root.DeskCatalog, root.DeskSim);
  }
})(typeof self !== "undefined" ? self : this, function (Catalog, Sim) {
  "use strict";

  const WEAPONS_DB = Catalog.WEAPONS_DB;
  const ENEMIES_DB = Catalog.ENEMIES_DB;

  function analyzeBattle(result, snapshot) {
    const stats = (result && result.stats) || {};
    const items = (snapshot && snapshot.items) || [];
    const wave = (result && result.wave) || (snapshot && snapshot.wave) || 1;
    const outcome = (result && result.outcome) || stats.outcome || "victory";

    const totalDmg = Math.max(1, stats.damageTotal || 0);
    const cats = stats.damageByCategory || { single: 0, aoe: 0, dot: 0, control: 0 };
    const singlePct = Math.round(((cats.single || 0) / totalDmg) * 100);
    const aoePct = Math.round(((cats.aoe || 0) / totalDmg) * 100);
    const dotPct = Math.round(((cats.dot || 0) / totalDmg) * 100);
    const controlPct = Math.round(((cats.control || 0) / totalDmg) * 100);

    // 整理每件道具战报并排序
    const itemStatsList = Object.keys(stats.damageByItemId || {})
      .map(function (id) {
        const s = stats.damageByItemId[id];
        return Object.assign({}, s, {
          pct: Math.round(((s.total || 0) / totalDmg) * 100)
        });
      })
      .sort(function (a, b) {
        return b.total - a.total;
      });

    const mvpItem = itemStatsList[0] || null;

    // 威胁最大的敌人类型
    const takenMap = stats.damageTakenByEnemyType || {};
    let topThreatType = null;
    let topThreatDmg = 0;
    const totalTaken = Math.max(1, stats.damageTaken || 0);
    Object.keys(takenMap).forEach(function (eType) {
      if (takenMap[eType] > topThreatDmg) {
        topThreatDmg = takenMap[eType];
        topThreatType = eType;
      }
    });

    const spawned = stats.enemiesSpawnedByType || {};
    const voiceCount = (spawned.voice || 0) + (spawned.voice_mini || 0);
    const bugCount = spawned.bug || 0;
    const tankCount = (spawned.ppt || 0) + (spawned.boss || 0);

    const reasons = [];
    const recommendations = [];

    // 规则 1：单体过高 + 分裂怪多/防线失守 → 补 AOE
    if (
      singlePct >= 62 &&
      aoePct < 18 &&
      (voiceCount >= 8 || topThreatType === "voice" || topThreatType === "voice_mini" || outcome === "defeat")
    ) {
      reasons.push({
        code: "too_single_target",
        metric: singlePct,
        wave: wave,
        message:
          "你 " +
          singlePct +
          "% 的伤害是单体输出，第 " +
          wave +
          " 波分裂怪/群怪较多（" +
          voiceCount +
          "只）"
      });
      recommendations.push({
        action: "add_aoe",
        items: ["暴走打印机", "碎纸风暴机", "高速激光复印炮"],
        text: "建议补一个范围伤害道具（如暴走打印机或碎纸风暴机）"
      });
    }

    // 规则 2：高速 Bug 怪冲线但控制不足
    if (
      (topThreatType === "bug" || (bugCount >= 8 && controlPct < 10)) &&
      (stats.damageTaken || 0) > 0
    ) {
      reasons.push({
        code: "lack_control",
        metric: controlPct,
        wave: wave,
        message: "高速乱码 Bug 冲线频繁，当前控制/减速伤害占比仅 " + controlPct + "%"
      });
      recommendations.push({
        action: "add_control",
        items: ["降噪耳机力场", "桌面涡轮小风扇", "桌面蓝牙音箱"],
        text: "建议搭配减速震退道具（如桌面小风扇或降噪耳机）拖住前排"
      });
    }

    // 规则 3：高血量 PPT/Boss 漏伤且持续毒伤/暴击偏低
    if (
      (topThreatType === "ppt" || topThreatType === "boss") &&
      dotPct < 15 &&
      tankCount > 0
    ) {
      reasons.push({
        code: "lack_sustained_dps",
        metric: dotPct,
        wave: wave,
        message:
          "高血量目标（" +
          (ENEMIES_DB[topThreatType] ? ENEMIES_DB[topThreatType].name : topThreatType) +
          "）造成了 " +
          Math.round((topThreatDmg / totalTaken) * 100) +
          "% 防线损失"
      });
      recommendations.push({
        action: "add_dot_or_crit",
        items: ["防辐射仙人掌", "工位常青绿萝", "青轴机械键盘"],
        text: "建议补充持续毒伤（仙人掌/绿萝）或高暴击穿透（青轴键盘）打穿前排"
      });
    }

    // 规则 4：缺少护盾防护且扣血严重
    if ((stats.shieldGenerated || 0) === 0 && (stats.damageTaken || 0) >= 35) {
      reasons.push({
        code: "no_shield",
        metric: stats.damageTaken || 0,
        wave: wave,
        message: "本波累计承伤 " + stats.damageTaken + " 点且没有任何护盾抵消"
      });
      recommendations.push({
        action: "add_shield",
        items: ["枸杞保温杯", "不粘甩锅盾", "人体工学靠枕"],
        text: "建议补充护盾防线道具（如枸杞保温杯或甩锅盾）提高容错率"
      });
    }

    // 规则 5：检测未触发的进化组合或可合成对
    if (Sim && typeof Sim.findEvolutionPair === "function") {
      const evoPair = Sim.findEvolutionPair(items);
      if (evoPair) {
        recommendations.push({
          action: "trigger_evolution",
          items: [evoPair.recipe.name],
          text:
            "背包内已有可进化组合：把【" +
            WEAPONS_DB[evoPair.catalystItem.type].shortName +
            "】拖到【" +
            WEAPONS_DB[evoPair.baseItem.type].shortName +
            "】上即可进化为【" +
            evoPair.recipe.name +
            "】！"
        });
      }
    }

    if (Sim && typeof Sim.findMergePair === "function") {
      const mergePair = Sim.findMergePair(items);
      if (mergePair) {
        recommendations.push({
          action: "merge_pair",
          items: [WEAPONS_DB[mergePair[0].type].shortName],
          text:
            "背包内有两件同阶【" +
            WEAPONS_DB[mergePair[0].type].shortName +
            "】，点击「理包」或拖拽即可二合一升阶！"
        });
      }
    }

    if (recommendations.length === 0) {
      recommendations.push({
        action: "keep_scaling",
        items: [],
        text:
          outcome === "victory"
            ? "当前输出与标签联动结构均衡，继续攒同阶合成或寻找催化道具冲击进化神装！"
            : "整体输出总量略低于波次强度，建议优先二合一提升主力武器等级或利用快充/咖啡因集中强化主C。"
      });
    }

    const primaryAdvice = formatDiagnosisCopy({
      outcome: outcome,
      wave: wave,
      singlePct: singlePct,
      aoePct: aoePct,
      dotPct: dotPct,
      controlPct: controlPct,
      reasons: reasons,
      recommendations: recommendations,
      mvpItem: mvpItem
    });

    return {
      outcome: outcome,
      wave: wave,
      totalDamage: stats.damageTotal || 0,
      damageTaken: stats.damageTaken || 0,
      shieldGenerated: stats.shieldGenerated || 0,
      breakdownPct: {
        single: singlePct,
        aoe: aoePct,
        dot: dotPct,
        control: controlPct
      },
      mvpItem: mvpItem,
      itemStatsList: itemStatsList,
      topThreat: topThreatType
        ? {
            type: topThreatType,
            name: ENEMIES_DB[topThreatType] ? ENEMIES_DB[topThreatType].name : topThreatType,
            damage: topThreatDmg
          }
        : null,
      reasons: reasons,
      recommendations: recommendations,
      summaryText: primaryAdvice
    };
  }

  function formatDiagnosisCopy(analysis) {
    if (analysis.reasons && analysis.reasons.length > 0 && analysis.recommendations && analysis.recommendations.length > 0) {
      const r0 = analysis.reasons[0];
      const rec0 = analysis.recommendations[0];
      return r0.message + "，" + rec0.text + "。";
    }
    if (analysis.recommendations && analysis.recommendations.length > 0) {
      return analysis.recommendations[0].text;
    }
    return "本波攻防数据平稳，继续优化工位摆位以激活更多标签共鸣。";
  }

  return {
    analyzeBattle: analyzeBattle,
    formatDiagnosisCopy: formatDiagnosisCopy
  };
});
