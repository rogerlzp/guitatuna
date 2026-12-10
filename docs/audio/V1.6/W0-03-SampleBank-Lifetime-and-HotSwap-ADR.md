# W0-03 — SampleBank / SampleZone Lifetime and Hot-Swap ADR

- Product: DaishuTuner / Makam Tuner
- Engine: Audio V1.6
- Status: Implemented first lease-based ownership slice; sanitizer and hardware gates remain open
- Date: 2026-12-10
- Branch: feat/audio-v16-w0-01-prepared-voice
- PR: #3 (Draft)

## 1. Context

The previous SampleBank published immutable SampleBankStorage snapshots through an atomic pointer, but findZone() returned a raw SampleZoneData*. String and drum voices retained pointers into a snapshot after lookup. Reclamation relied on a 10-second sample-counter horizon, RT epoch distance, and active-voice count. Those are heuristics, not a proof that all readers have stopped using the PCM.

A hot swap can publish a new snapshot while a voice still reads the previous snapshot. The old storage must remain alive until every such reader releases ownership.

## 2. Decision

Use explicit snapshot leases with a two-stage lock-free acquisition protocol.

### 2.1 Acquisition protocol

1. Reader increments acquiringReaders_ using sequentially-consistent ordering.
2. Reader loads activeStorage_ using sequentially-consistent ordering.
3. If non-null, reader increments that storage's readers lease count.
4. Reader decrements acquiringReaders_.
5. acquireZone() searches only within the leased snapshot and returns SampleZoneHandle { zone, storage }. If no zone matches, it releases the lease before returning an empty handle.

The acquisition-window counter closes the race where a reader has loaded an old pointer but has not yet incremented that snapshot's lease count. With the SC ordering, a publisher/reclaimer either sees the acquisition window or sees the established storage lease.

### 2.2 Publication and reclamation

- A writer builds a complete immutable snapshot off the audio thread and atomically exchanges it into activeStorage_.
- The previous active snapshot moves to the non-RT retired list.
- RT release only decrements the storage lease and aggregate diagnostic count. It never deletes storage or frees PCM. The look-ahead worker periodically reclaims drained retired snapshots on a non-RT thread, including when no new plan snapshots arrive.
- Non-RT reclaimRetired() deletes a retired snapshot only when acquiringReaders_ == 0 and that snapshot's readers == 0.
- The old time/epoch/active-voice heuristic is no longer used as a memory-safety condition.

### 2.3 Long-lived ownership

- WaveguideStringVoice owns a snapshot lease for the entire period in which zone_ may be read.
- DrumPlaybackVoice owns a snapshot lease for the entire period in which buf_ may be read from a SampleZone.
- The engine transfers the lease at trigger time and releases it after natural completion, choke completion, voice stealing, reset/prepare, or engine teardown.
- Scheduler sample-availability probes and metadata reads (hasInstrument, zoneCount) use short-lived leases.

## 3. Real-Time Constraints

- No mutex, heap allocation, vector mutation, or destruction is performed by lease acquire/release on the audio callback.
- RT acquire/release operations are bounded atomic operations plus immutable vector traversal.
- Storage deletion and retired-list mutation remain non-RT only.
- Writers must be serialized by the engine's nonRtMutex_; direct concurrent builder/publisher calls are unsupported.
- AudioEngineCore destruction requires the host to stop/quiesce the audio callback first. The destructor joins the look-ahead worker and releases voice leases before SampleBank destruction.

## 4. Tests Added

- SampleBankLeaseLifetimeAndHotSwap: hold an old zone lease across 64 successive publications and reclamation attempts; verify the old PCM remains readable; release and verify reclamation.
- Concurrent reader/writer test: one reader repeatedly acquires and reads zones while a writer publishes 4,000 replacements; values must match a complete published version, with no outstanding leases or retired snapshots after quiescence.
- Engine integration tests: sample-backed guitar and percussion voices remain leased across clear/while reading; their leases reach zero only after voice completion.
- Existing C++ offline, prepared voice, and scheduler suites remain enabled.

## 5. Remaining Gates

1. Run the latest PR HEAD through C++ Host, Python, and Android NDK/Kotlin CI; older W0-01 CI results do not validate this change.
2. Run TSan/ASan where supported.
3. Stress long sample-backed guitar and percussion voices during repeated load/register/clear, voice steal, choke, prepare, and teardown.
4. Validate Android device hot swaps and callback P99.9/XRun under load.

## 6. Release Decision

This ADR records the implemented lease protocol, not a declaration of complete production certification. W0-03 remains open until sanitizer and hardware gates are evidenced. PR #3 remains Draft.
