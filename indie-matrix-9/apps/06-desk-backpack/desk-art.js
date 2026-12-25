(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory();
  } else {
    root.DeskArt = factory();
  }
})(typeof self !== "undefined" ? self : this, function () {
  "use strict";

  function rr(c, x, y, w, h, r) {
    var rad = Math.min(r || 0, w * 0.5, h * 0.5);
    c.beginPath();
    c.moveTo(x + rad, y);
    c.lineTo(x + w - rad, y);
    c.arcTo(x + w, y, x + w, y + rad, rad);
    c.lineTo(x + w, y + h - rad);
    c.arcTo(x + w, y + h, x + w - rad, y + h, rad);
    c.lineTo(x + rad, y + h);
    c.arcTo(x, y + h, x, y + h - rad, rad);
    c.lineTo(x, y + rad);
    c.arcTo(x, y, x + rad, y, rad);
    c.closePath();
  }

  function drawWeaponIcon(ctx, weaponId, cx, cy, size, level) {
    var s = (size || 32) * 0.44;
    var lv = level || 1;
    var accent = lv >= 5 ? "#B8862D" : lv === 4 ? "#7E579E" : lv === 3 ? "#4A6FA5" : lv === 2 ? "#4D8B68" : "#6E6152";
    ctx.save();
    ctx.translate(cx, cy);
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    ctx.lineWidth = Math.max(1.2, s * 0.085);
    ctx.strokeStyle = "#2F261E";

    switch (weaponId) {
      case "americano":
      case "espresso_shot": {
        // 透明冰杯 / 浓缩杯 + 黑吸管
        ctx.beginPath();
        ctx.moveTo(s * 0.14, -s * 0.35);
        ctx.lineTo(s * 0.28, -s * 0.92);
        ctx.strokeStyle = "#2A241E";
        ctx.lineWidth = Math.max(1.6, s * 0.14);
        ctx.stroke();

        ctx.strokeStyle = "#2F261E";
        ctx.lineWidth = Math.max(1.2, s * 0.08);
        var topW = weaponId === "espresso_shot" ? 0.56 : 0.62;
        var botH = weaponId === "espresso_shot" ? 0.56 : 0.78;
        ctx.fillStyle = "rgba(224, 236, 240, 0.85)";
        ctx.beginPath();
        ctx.moveTo(-s * topW, -s * 0.42);
        ctx.lineTo(s * topW, -s * 0.42);
        ctx.lineTo(s * (topW * 0.76), s * botH);
        ctx.lineTo(-s * (topW * 0.76), s * botH);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = weaponId === "espresso_shot" ? "#2E1C14" : "#4A2E1E";
        ctx.beginPath();
        ctx.moveTo(-s * (topW * 0.9), -s * 0.12);
        ctx.lineTo(s * (topW * 0.9), -s * 0.12);
        ctx.lineTo(s * (topW * 0.73), s * (botH - 0.06));
        ctx.lineTo(-s * (topW * 0.73), s * (botH - 0.06));
        ctx.closePath();
        ctx.fill();

        if (weaponId === "americano") {
          ctx.fillStyle = "rgba(255,255,255,0.62)";
          ctx.fillRect(-s * 0.3, -s * 0.04, s * 0.28, s * 0.28);
          ctx.fillRect(s * 0.04, s * 0.08, s * 0.24, s * 0.24);
        }
        // 杯盖
        ctx.fillStyle = "#F5EFE4";
        rr(ctx, -s * (topW + 0.06), -s * 0.56, s * (topW + 0.06) * 2, s * 0.18, s * 0.07);
        ctx.fill();
        ctx.stroke();
        break;
      }

      case "cold_brew_cannon": {
        // 黄铜支架冰滴壶
        ctx.fillStyle = "#C9A24D";
        ctx.fillRect(-s * 0.62, -s * 0.05, s * 1.24, s * 0.12);
        ctx.fillStyle = "#DAE8EE";
        rr(ctx, -s * 0.42, -s * 0.74, s * 0.84, s * 0.72, s * 0.16);
        ctx.fill(); ctx.stroke();
        rr(ctx, -s * 0.48, s * 0.06, s * 0.96, s * 0.70, s * 0.18);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#3E2618";
        ctx.fillRect(-s * 0.40, s * 0.30, s * 0.80, s * 0.40);
        ctx.fillStyle = "#C9A24D";
        ctx.fillRect(-s * 0.16, -s * 0.06, s * 0.32, s * 0.14);
        break;
      }

      case "matcha": {
        ctx.fillStyle = "#F5EFE4";
        ctx.beginPath();
        ctx.moveTo(-s * 0.56, -s * 0.45);
        ctx.lineTo(s * 0.56, -s * 0.45);
        ctx.lineTo(s * 0.42, s * 0.72);
        ctx.lineTo(-s * 0.42, s * 0.72);
        ctx.closePath();
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#6F975B";
        ctx.fillRect(-s * 0.46, -s * 0.05, s * 0.92, s * 0.68);
        ctx.fillStyle = "#C9B390";
        rr(ctx, -s * 0.5, -s * 0.16, s * 1.0, s * 0.24, s * 0.05);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#F5EFE4";
        rr(ctx, -s * 0.62, -s * 0.62, s * 1.24, s * 0.20, s * 0.08);
        ctx.fill(); ctx.stroke();
        break;
      }

      case "thermos": {
        ctx.fillStyle = "#C5C9CE";
        rr(ctx, -s * 0.36, -s * 0.52, s * 0.72, s * 1.28, s * 0.16);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#5B5650";
        rr(ctx, -s * 0.34, -s * 0.80, s * 0.68, s * 0.32, s * 0.10);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#B54B34";
        ctx.beginPath(); ctx.arc(0, s * 0.16, s * 0.13, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "rgba(255,255,255,0.45)";
        ctx.fillRect(-s * 0.22, -s * 0.40, s * 0.12, s * 1.0);
        break;
      }

      case "keyboard":
      case "quantum_keyboard": {
        var isQ = weaponId === "quantum_keyboard";
        ctx.fillStyle = isQ ? "#C9A24D" : "#D6CEC0";
        rr(ctx, -s * 0.88, -s * 0.44, s * 1.76, s * 0.88, s * 0.14);
        ctx.fill(); ctx.stroke();
        for (var kr = 0; kr < 3; kr++) {
          for (var kc = 0; kc < 5; kc++) {
            var kx = -s * 0.76 + kc * s * 0.31;
            var ky = -s * 0.32 + kr * s * 0.23;
            var kw = kr === 2 && kc === 1 ? s * 0.86 : s * 0.26;
            if (kr === 2 && (kc === 2 || kc === 3)) continue;
            ctx.fillStyle = kr === 0 && kc === 0 ? "#C84B31" : isQ && kr === 1 ? "#E8DFC8" : "#F8F3EA";
            rr(ctx, kx, ky, kw, s * 0.19, s * 0.04);
            ctx.fill();
            ctx.lineWidth = Math.max(0.8, s * 0.04);
            ctx.stroke();
          }
        }
        break;
      }

      case "pan":
      case "titanium_wok": {
        var isTi = weaponId === "titanium_wok";
        ctx.strokeStyle = "#2F261E";
        ctx.fillStyle = "#8C5430";
        ctx.save();
        ctx.rotate(0.68);
        rr(ctx, s * 0.42, -s * 0.14, s * 0.56, s * 0.28, s * 0.1);
        ctx.fill(); ctx.stroke();
        ctx.restore();
        ctx.fillStyle = isTi ? "#A8B2BA" : "#35322E";
        ctx.beginPath(); ctx.arc(-s * 0.08, -s * 0.06, s * 0.62, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.fillStyle = isTi ? "#CFD6DC" : "#4A4640";
        ctx.beginPath(); ctx.arc(-s * 0.08, -s * 0.06, s * 0.46, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "rgba(255,255,255,0.28)";
        ctx.beginPath(); ctx.arc(-s * 0.22, -s * 0.20, s * 0.14, 0, Math.PI * 2); ctx.fill();
        break;
      }

      case "cactus":
      case "pothos":
      case "venus_desk_trap": {
        // 赤陶花盆 + 绿植剪影
        ctx.fillStyle = "#B8734A";
        ctx.beginPath();
        ctx.moveTo(-s * 0.46, s * 0.22); ctx.lineTo(s * 0.46, s * 0.22);
        ctx.lineTo(s * 0.34, s * 0.78); ctx.lineTo(-s * 0.34, s * 0.78);
        ctx.closePath(); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C9855B";
        rr(ctx, -s * 0.54, s * 0.12, s * 1.08, s * 0.18, s * 0.05); ctx.fill(); ctx.stroke();
        if (weaponId === "cactus") {
          ctx.fillStyle = "#487E4E";
          rr(ctx, -s * 0.22, -s * 0.72, s * 0.44, s * 0.88, s * 0.22); ctx.fill(); ctx.stroke();
          rr(ctx, -s * 0.56, -s * 0.36, s * 0.34, s * 0.20, s * 0.10); ctx.fill(); ctx.stroke();
          rr(ctx, s * 0.22, -s * 0.52, s * 0.34, s * 0.20, s * 0.10); ctx.fill(); ctx.stroke();
        } else {
          ctx.fillStyle = weaponId === "venus_desk_trap" ? "#2E6139" : "#4E8A55";
          var leaves = [[-0.36, -0.25, -0.6], [0.36, -0.22, 0.6], [0, -0.46, 0], [-0.52, 0.16, -1.1], [0.52, 0.18, 1.1]];
          for (var lf = 0; lf < leaves.length; lf++) {
            ctx.save();
            ctx.translate(leaves[lf][0] * s, leaves[lf][1] * s);
            ctx.rotate(leaves[lf][2]);
            ctx.beginPath(); ctx.ellipse(0, 0, s * 0.20, s * 0.34, 0, 0, Math.PI * 2);
            ctx.fill(); ctx.stroke();
            ctx.restore();
          }
          if (weaponId === "venus_desk_trap") {
            ctx.fillStyle = "#B54B34";
            ctx.beginPath(); ctx.arc(0, -s * 0.32, s * 0.16, 0, Math.PI * 2); ctx.fill();
          }
        }
        break;
      }

      case "headphones":
      case "subwoofer_array": {
        if (weaponId === "subwoofer_array") {
          ctx.fillStyle = "#2E2A26";
          rr(ctx, -s * 0.66, -s * 0.66, s * 1.32, s * 1.32, s * 0.16); ctx.fill(); ctx.stroke();
          ctx.fillStyle = "#524B44";
          ctx.beginPath(); ctx.arc(0, -s * 0.26, s * 0.26, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
          ctx.fillStyle = "#C9A24D";
          ctx.beginPath(); ctx.arc(0, s * 0.24, s * 0.34, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
          ctx.fillStyle = "#2E2A26";
          ctx.beginPath(); ctx.arc(0, s * 0.24, s * 0.14, 0, Math.PI * 2); ctx.fill();
        } else {
          ctx.strokeStyle = "#35302A";
          ctx.lineWidth = Math.max(3, s * 0.22);
          ctx.beginPath(); ctx.arc(0, s * 0.04, s * 0.58, Math.PI * 1.05, Math.PI * 1.95); ctx.stroke();
          ctx.lineWidth = Math.max(1.2, s * 0.08);
          ctx.fillStyle = "#524B44";
          rr(ctx, -s * 0.72, -s * 0.08, s * 0.30, s * 0.66, s * 0.12); ctx.fill(); ctx.stroke();
          rr(ctx, s * 0.42, -s * 0.08, s * 0.30, s * 0.66, s * 0.12); ctx.fill(); ctx.stroke();
        }
        break;
      }

      case "printer":
      case "laser_copier": {
        ctx.fillStyle = "#EDE6DA";
        rr(ctx, -s * 0.72, -s * 0.28, s * 1.44, s * 0.76, s * 0.12); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#FFFFFF";
        ctx.fillRect(-s * 0.42, -s * 0.74, s * 0.84, s * 0.48);
        ctx.strokeRect(-s * 0.42, -s * 0.74, s * 0.84, s * 0.48);
        ctx.fillStyle = weaponId === "laser_copier" ? "#C84B31" : "#59534B";
        ctx.fillRect(-s * 0.50, s * 0.12, s * 1.0, s * 0.16);
        ctx.fillStyle = "#FFFFFF";
        ctx.fillRect(-s * 0.38, s * 0.26, s * 0.76, s * 0.46);
        ctx.strokeRect(-s * 0.38, s * 0.26, s * 0.76, s * 0.46);
        break;
      }

      case "luckycat": {
        ctx.fillStyle = "#F7F2E8";
        ctx.beginPath(); ctx.arc(0, s * 0.08, s * 0.54, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(-s * 0.42, -s * 0.24); ctx.lineTo(-s * 0.28, -s * 0.68); ctx.lineTo(-s * 0.06, -s * 0.40); ctx.closePath(); ctx.fill(); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(s * 0.42, -s * 0.24); ctx.lineTo(s * 0.28, -s * 0.68); ctx.lineTo(s * 0.06, -s * 0.40); ctx.closePath(); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C84B31";
        rr(ctx, -s * 0.42, s * 0.32, s * 0.84, s * 0.18, s * 0.08); ctx.fill();
        ctx.fillStyle = "#C9A24D";
        ctx.beginPath(); ctx.arc(0, s * 0.48, s * 0.14, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#2F261E";
        ctx.beginPath(); ctx.arc(-s * 0.20, 0, s * 0.06, 0, Math.PI * 2); ctx.arc(s * 0.20, 0, s * 0.06, 0, Math.PI * 2); ctx.fill();
        break;
      }

      case "charger": {
        ctx.fillStyle = "#A3A8AD";
        ctx.fillRect(-s * 0.26, -s * 0.82, s * 0.14, s * 0.36);
        ctx.fillRect(s * 0.12, -s * 0.82, s * 0.14, s * 0.36);
        ctx.fillStyle = "#F5EFE4";
        rr(ctx, -s * 0.56, -s * 0.46, s * 1.12, s * 1.10, s * 0.18); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C9A24D";
        rr(ctx, -s * 0.22, s * 0.26, s * 0.44, s * 0.16, s * 0.05); ctx.fill();
        break;
      }

      case "stapler": {
        ctx.fillStyle = "#4F4B46";
        rr(ctx, -s * 0.72, s * 0.24, s * 1.44, s * 0.26, s * 0.08); ctx.fill(); ctx.stroke();
        ctx.save();
        ctx.rotate(-0.18);
        ctx.fillStyle = "#8C8478";
        rr(ctx, -s * 0.68, -s * 0.22, s * 1.38, s * 0.34, s * 0.10); ctx.fill(); ctx.stroke();
        ctx.restore();
        break;
      }

      case "sticky_note": {
        ctx.fillStyle = "#E8D47A";
        rr(ctx, -s * 0.52, -s * 0.42, s * 1.04, s * 1.04, s * 0.06); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#F6E59C";
        ctx.beginPath();
        ctx.moveTo(-s * 0.58, -s * 0.54); ctx.lineTo(s * 0.48, -s * 0.54);
        ctx.lineTo(s * 0.48, s * 0.22); ctx.lineTo(s * 0.18, s * 0.52); ctx.lineTo(-s * 0.58, s * 0.52);
        ctx.closePath(); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#D4BA56";
        ctx.beginPath(); ctx.moveTo(s * 0.48, s * 0.22); ctx.lineTo(s * 0.18, s * 0.22); ctx.lineTo(s * 0.18, s * 0.52); ctx.closePath(); ctx.fill();
        break;
      }

      case "ruler": {
        ctx.fillStyle = "#C9CFD4";
        rr(ctx, -s * 0.88, -s * 0.26, s * 1.76, s * 0.52, s * 0.05); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = "#3A3228";
        ctx.lineWidth = Math.max(0.9, s * 0.05);
        for (var rx = -0.7; rx <= 0.72; rx += 0.2) {
          ctx.beginPath(); ctx.moveTo(rx * s, -s * 0.26); ctx.lineTo(rx * s, -s * (Math.abs(rx) < 0.05 ? -0.04 : 0.02)); ctx.stroke();
        }
        break;
      }

      case "blue_glasses": {
        ctx.strokeStyle = "#4A4036";
        ctx.lineWidth = Math.max(1.5, s * 0.11);
        ctx.fillStyle = "rgba(195, 224, 232, 0.45)";
        rr(ctx, -s * 0.80, -s * 0.28, s * 0.66, s * 0.52, s * 0.18); ctx.fill(); ctx.stroke();
        rr(ctx, s * 0.14, -s * 0.28, s * 0.66, s * 0.52, s * 0.18); ctx.fill(); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(-s * 0.14, -s * 0.04); ctx.lineTo(s * 0.14, -s * 0.04); ctx.stroke();
        break;
      }

      case "mini_fan": {
        ctx.fillStyle = "#D8D0C2";
        rr(ctx, -s * 0.34, s * 0.44, s * 0.68, s * 0.28, s * 0.08); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#F0EAE0";
        ctx.beginPath(); ctx.arc(0, -s * 0.14, s * 0.56, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#7D756A";
        for (var fb = 0; fb < 3; fb++) {
          ctx.save(); ctx.translate(0, -s * 0.14); ctx.rotate((fb * Math.PI * 2) / 3);
          ctx.beginPath(); ctx.ellipse(0, -s * 0.24, s * 0.13, s * 0.24, 0, 0, Math.PI * 2); ctx.fill();
          ctx.restore();
        }
        ctx.fillStyle = "#C9A24D";
        ctx.beginPath(); ctx.arc(0, -s * 0.14, s * 0.13, 0, Math.PI * 2); ctx.fill();
        break;
      }

      case "shredder": {
        ctx.fillStyle = "#8C867E";
        rr(ctx, -s * 0.62, -s * 0.46, s * 1.24, s * 0.96, s * 0.10); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#2E2A26";
        ctx.fillRect(-s * 0.46, -s * 0.22, s * 0.92, s * 0.14);
        ctx.fillStyle = "#FFFFFF";
        for (var sp = -2; sp <= 2; sp++) {
          ctx.fillRect(sp * s * 0.16 - s * 0.04, s * 0.12, s * 0.09, s * 0.46 + (sp % 2 === 0 ? s * 0.14 : 0));
        }
        break;
      }

      case "ergo_chair": {
        // 暖棕灯芯绒工位护腰抱枕
        ctx.fillStyle = "#C49A6A";
        rr(ctx, -s * 0.70, -s * 0.50, s * 1.40, s * 1.00, s * 0.34); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = "rgba(92, 62, 32, 0.38)";
        for (var cy2 = -0.3; cy2 <= 0.32; cy2 += 0.3) {
          ctx.beginPath(); ctx.moveTo(-s * 0.58, cy2 * s); ctx.lineTo(s * 0.58, cy2 * s); ctx.stroke();
        }
        break;
      }

      case "mouse_macro": {
        ctx.fillStyle = "#3E3934";
        rr(ctx, -s * 0.42, -s * 0.68, s * 0.84, s * 1.36, s * 0.40); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = "#C9A24D";
        ctx.beginPath(); ctx.moveTo(0, -s * 0.68); ctx.lineTo(0, -s * 0.08); ctx.stroke();
        ctx.fillStyle = "#F5EFE4";
        rr(ctx, -s * 0.09, -s * 0.46, s * 0.18, s * 0.28, s * 0.08); ctx.fill();
        break;
      }

      case "stylus_pen": {
        ctx.save(); ctx.rotate(-0.68);
        ctx.fillStyle = "#D4D8DC";
        rr(ctx, -s * 0.14, -s * 0.82, s * 0.28, s * 1.42, s * 0.10); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#2E2A26";
        ctx.beginPath(); ctx.moveTo(-s * 0.14, s * 0.60); ctx.lineTo(s * 0.14, s * 0.60); ctx.lineTo(0, s * 0.90); ctx.closePath(); ctx.fill();
        ctx.restore();
        break;
      }

      case "bluetooth_spk": {
        ctx.fillStyle = "#5A534A";
        rr(ctx, -s * 0.70, -s * 0.44, s * 1.40, s * 0.88, s * 0.22); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#38322C";
        ctx.beginPath(); ctx.arc(-s * 0.28, 0, s * 0.24, 0, Math.PI * 2); ctx.arc(s * 0.28, 0, s * 0.24, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#C9A24D";
        ctx.beginPath(); ctx.arc(-s * 0.28, 0, s * 0.07, 0, Math.PI * 2); ctx.arc(s * 0.28, 0, s * 0.07, 0, Math.PI * 2); ctx.fill();
        break;
      }

      case "expense_form": {
        ctx.fillStyle = "#C4A574";
        rr(ctx, -s * 0.56, -s * 0.68, s * 1.12, s * 1.38, s * 0.10); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#FAF5EC";
        ctx.fillRect(-s * 0.42, -s * 0.44, s * 0.84, s * 0.98);
        ctx.fillStyle = "#8C8478";
        rr(ctx, -s * 0.26, -s * 0.78, s * 0.52, s * 0.24, s * 0.06); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = "#C84B31";
        ctx.beginPath(); ctx.arc(s * 0.18, s * 0.26, s * 0.16, 0, Math.PI * 2); ctx.stroke();
        break;
      }

      case "overclock_chip": {
        ctx.fillStyle = "#9BA2A8";
        rr(ctx, -s * 0.58, -s * 0.58, s * 1.16, s * 1.16, s * 0.10); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C4782A";
        for (var fn = -2; fn <= 2; fn++) {
          ctx.fillRect(-s * 0.44, fn * s * 0.20 - s * 0.05, s * 0.88, s * 0.10);
        }
        break;
      }

      case "ink_cartridge": {
        ctx.fillStyle = "#2F2C29";
        rr(ctx, -s * 0.68, -s * 0.34, s * 1.36, s * 0.68, s * 0.12); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#69625A";
        ctx.fillRect(-s * 0.44, -s * 0.14, s * 0.88, s * 0.28);
        ctx.fillStyle = "#C9A24D";
        ctx.fillRect(-s * 0.68, -s * 0.20, s * 0.14, s * 0.40);
        break;
      }

      case "fertilizer": {
        ctx.fillStyle = "#487E4E";
        rr(ctx, -s * 0.40, -s * 0.22, s * 0.80, s * 0.96, s * 0.16); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#EDE6DA";
        ctx.fillRect(-s * 0.30, s * 0.06, s * 0.60, s * 0.42);
        ctx.fillStyle = "#2F261E";
        rr(ctx, -s * 0.18, -s * 0.72, s * 0.36, s * 0.50, s * 0.12); ctx.fill();
        break;
      }

      default: {
        ctx.fillStyle = accent;
        rr(ctx, -s * 0.52, -s * 0.52, s * 1.04, s * 1.04, s * 0.18);
        ctx.fill(); ctx.stroke();
        break;
      }
    }

    ctx.restore();
  }

  function drawEnemyIcon(ctx, enemyId, cx, cy, radius) {
    var r = radius || 12;
    ctx.save();
    ctx.translate(cx, cy);
    ctx.lineWidth = Math.max(1.2, r * 0.1);
    ctx.strokeStyle = "#2F261E";

    switch (enemyId) {
      case "doc":
        ctx.fillStyle = "#FFFFFF";
        rr(ctx, -r * 0.72, -r * 0.88, r * 1.44, r * 1.76, r * 0.14);
        ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C84B31";
        ctx.fillRect(-r * 0.46, -r * 0.46, r * 0.92, r * 0.22);
        ctx.fillStyle = "#8C8478";
        ctx.fillRect(-r * 0.46, 0, r * 0.92, r * 0.12);
        ctx.fillRect(-r * 0.46, r * 0.30, r * 0.64, r * 0.12);
        break;

      case "bug":
        ctx.fillStyle = "#C84B31";
        ctx.beginPath(); ctx.ellipse(0, r * 0.08, r * 0.62, r * 0.74, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#2F261E";
        ctx.beginPath(); ctx.arc(0, -r * 0.56, r * 0.32, 0, Math.PI * 2); ctx.fill();
        ctx.strokeStyle = "#2F261E";
        for (var leg = -1; leg <= 1; leg++) {
          ctx.beginPath(); ctx.moveTo(-r * 0.6, leg * r * 0.28); ctx.lineTo(-r * 0.96, leg * r * 0.36); ctx.stroke();
          ctx.beginPath(); ctx.moveTo(r * 0.6, leg * r * 0.28); ctx.lineTo(r * 0.96, leg * r * 0.36); ctx.stroke();
        }
        break;

      case "voice":
      case "voice_mini":
        ctx.fillStyle = enemyId === "voice" ? "#B83B2A" : "#D97757";
        ctx.beginPath(); ctx.arc(0, 0, r * 0.80, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = "#FFF8EC";
        ctx.lineWidth = Math.max(1.4, r * 0.14);
        ctx.beginPath(); ctx.arc(-r * 0.22, 0, r * 0.28, -0.8, 0.8); ctx.stroke();
        ctx.beginPath(); ctx.arc(-r * 0.22, 0, r * 0.52, -0.8, 0.8); ctx.stroke();
        break;

      case "ppt":
        ctx.fillStyle = "#E8DFC8";
        rr(ctx, -r * 0.84, -r * 0.62, r * 1.68, r * 1.24, r * 0.12); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C84B31";
        ctx.beginPath(); ctx.moveTo(-r * 0.12, 0); ctx.arc(-r * 0.12, 0, r * 0.40, 0, Math.PI * 0.85); ctx.closePath(); ctx.fill();
        ctx.fillStyle = "#4A6FA5";
        ctx.fillRect(r * 0.36, -r * 0.32, r * 0.22, r * 0.64);
        break;

      case "boss":
      default:
        // 堆成山的加急牛皮纸档案夹 Boss
        ctx.fillStyle = "#A97D4F";
        rr(ctx, -r * 0.88, -r * 0.54, r * 1.76, r * 1.18, r * 0.14); ctx.fill(); ctx.stroke();
        ctx.fillStyle = "#C84B31";
        ctx.fillRect(-r * 0.90, -r * 0.16, r * 1.80, r * 0.30);
        ctx.fillStyle = "#F5EFE4";
        ctx.fillRect(-r * 0.54, -r * 0.78, r * 1.08, r * 0.32);
        ctx.strokeRect(-r * 0.54, -r * 0.78, r * 1.08, r * 0.32);
        ctx.fillStyle = "#2F261E";
        ctx.beginPath(); ctx.arc(-r * 0.32, r * 0.32, r * 0.12, 0, Math.PI * 2); ctx.arc(r * 0.32, r * 0.32, r * 0.12, 0, Math.PI * 2); ctx.fill();
        break;
    }

    ctx.restore();
  }

  var thumbCache = {};
  function getThumbDataUrl(weaponId, pxSize, level) {
    var sz = pxSize || 64;
    var key = weaponId + "_" + sz + "_" + (level || 1);
    if (thumbCache[key]) return thumbCache[key];
    if (typeof document === "undefined") return "";
    try {
      var cvs = document.createElement("canvas");
      cvs.width = sz;
      cvs.height = sz;
      var c = cvs.getContext("2d");
      drawWeaponIcon(c, weaponId, sz * 0.5, sz * 0.5, sz * 0.92, level || 1);
      var url = cvs.toDataURL("image/png");
      thumbCache[key] = url;
      return url;
    } catch (e) {
      return "";
    }
  }

  return {
    drawWeaponIcon: drawWeaponIcon,
    drawEnemyIcon: drawEnemyIcon,
    getThumbDataUrl: getThumbDataUrl
  };
});
