#!/usr/bin/env node
"use strict";

const Sim = require("../sim-engine.js");

function main() {
  const fs = require("fs");
  try {
    const raw = fs.readFileSync(0, "utf8");
    const payload = JSON.parse(raw || "{}");
    const snapshot = payload.snapshot;
    const expectedHash = String(payload.expectedHash || "");
    const expectedWave = Number(payload.expectedWave || (snapshot && snapshot.wave) || 0);
    if (!snapshot || typeof snapshot !== "object" || !Array.isArray(snapshot.items)) {
      process.stdout.write(JSON.stringify({ ok: false, verified: false, error: "Invalid snapshot payload" }));
      process.exit(0);
      return;
    }

    const result = Sim.simulateWave(snapshot, { recordEvents: false });
    const actualHash = String(result.eventHash || "");
    const verified =
      result.outcome === "victory" &&
      result.wave === expectedWave &&
      expectedHash.length > 0 &&
      actualHash === expectedHash;

    process.stdout.write(
      JSON.stringify({
        ok: verified,
        verified: verified,
        outcome: result.outcome,
        wave: result.wave,
        expectedWave: expectedWave,
        eventHash: actualHash,
        expectedHash: expectedHash,
        ticks: result.stats.ticks,
        damageTotal: result.stats.damageTotal
      })
    );
  } catch (err) {
    process.stdout.write(
      JSON.stringify({
        ok: false,
        verified: false,
        error: err && err.message ? err.message : String(err)
      })
    );
  }
}

main();
