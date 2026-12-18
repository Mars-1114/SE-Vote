import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ballotError, contextKey, draftKey, initialDraft, restoreDraft, submissionPayload, clearVotingDrafts, reconcileDrafts } from '../src/lib/voting.ts';
const context = (count = 3, overrides = {}) => ({
  week: 1, mode: 'VOTING', reviewer: { reviewerId: 'r1', isQualified: true }, canSubmit: true,
  presenters: Array.from({ length: count }, (_, i) => ({ presenterId: 'p' + i, presenterName: '同學' + i, presentOrder: i + 1 })),
  submission: null, ...overrides,
});
for (const count of [2, 3, 4]) test(count + ' presenters: one distinct best/worst, implicit B, compact payload', () => {
  const c = context(count), draft = { ...initialDraft(c), bestPresenterId: 'p0', worstPresenterId: 'p1' };
  assert.equal(ballotError(c, initialDraft(c)), '請選擇一位最佳及另一位最差報告者。');
  assert.equal(ballotError(c, draft), null);
  assert.ok(ballotError(c, { ...draft, worstPresenterId: 'p0' }));
  assert.ok(ballotError(c, { ...draft, bestPresenterId: 'outside' }));
  assert.deepEqual(submissionPayload(c, draft), { bestPresenterId: 'p0', worstPresenterId: 'p1', comment: '' });
});
test('roll call explicitly submits null choices with untouched optional comment', () => {
  const c = context(1, { mode: 'ROLL_CALL' }), d = { ...initialDraft(c), comment: '心得\n含逗號,與「引號」' };
  assert.equal(ballotError(c, d), null);
  assert.deepEqual(submissionPayload(c, d), { bestPresenterId: null, worstPresenterId: null, comment: d.comment });
});
test('no class / qualification denial cannot submit', () => {
  assert.ok(ballotError(context(0, { mode: 'NO_CLASS', canSubmit: false }), initialDraft(context())));
  assert.ok(ballotError(context(2, { canSubmit: false }), initialDraft(context())));
});
test('draft namespace isolates reviewer, week and mode; presenter changes reset editor', () => {
  const c = context();
  for (const other of [context(3, { week: 2 }), context(3, { reviewer: { reviewerId: 'r2' } }), context(1, { mode: 'ROLL_CALL' })])
    assert.notEqual(draftKey(c), draftKey(other));
  assert.notEqual(contextKey(c), contextKey(context(2)));
});
test('restores valid unfinished selection and step; malformed storage falls back safely', () => {
  const c = context(), draft = { ...initialDraft(c), bestPresenterId: 'p0', step: 1, comment: '未完成' };
  assert.deepEqual(restoreDraft(c, JSON.stringify(draft)), draft);
  for (const raw of ['broken', 'null', '{}', JSON.stringify({ ...draft, step: 8 }), JSON.stringify({ ...draft, bestPresenterId: 'old' })])
    assert.equal(restoreDraft(c, raw), null);
});
test('server submission supersedes stale draft; saved values restored without local draft', () => {
  const c = context(3, { submission: { bestPresenterId: 'p1', worstPresenterId: 'p2', comment: '已送出', submissionDateTime: '2026-12-15T10:00:00+08:00' } });
  assert.equal(initialDraft(c).comment, '已送出');
  assert.equal(restoreDraft(c, null), null);
  assert.equal(restoreDraft(c, JSON.stringify(initialDraft(context()))), null);
});
test('same-second server replacement supersedes the draft based on the previous save', () => {
  const submission = { bestPresenterId: 'p1', worstPresenterId: 'p2', comment: 'first', submissionDateTime: '2026-12-15T10:00:00+08:00' };
  const original = context(3, { submission });
  const draft = { ...initialDraft(original), comment: 'unfinished', step: 2 };
  assert.deepEqual(restoreDraft(original, JSON.stringify(draft)), draft);
  for (const replacement of [{ comment: 'replacement' }, { bestPresenterId: 'p0' }]) {
    const updated = context(3, { submission: { ...submission, ...replacement } });
    assert.equal(restoreDraft(updated, JSON.stringify(draft)), null);
  }
});
test('UTF-16 comment limit matches backend; null/non-string comments rejected', () => {
  const c = context(1, { mode: 'ROLL_CALL' }), d = initialDraft(c);
  assert.equal(ballotError(c, { ...d, comment: '😀'.repeat(100) }), null);
  assert.ok(ballotError(c, { ...d, comment: '😀'.repeat(101) }));
  assert.equal(restoreDraft(c, JSON.stringify({ ...d, comment: null })), null);
});
test('mode switch and denial discard obsolete drafts; logout removes all drafts and legacy keys', () => {
  const values = new Map();
  globalThis.sessionStorage = new Proxy({
    getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), removeItem: key => values.delete(key),
  }, { ownKeys: () => [...values.keys()], getOwnPropertyDescriptor: () => ({ enumerable: true, configurable: true }) });
  const voting = context(), rollCall = context(1, { mode: 'ROLL_CALL' });
  sessionStorage.setItem(draftKey(voting), 'v');
  sessionStorage.setItem(draftKey(rollCall), 'r');
  sessionStorage.setItem(draftKey(context(3, { week: 2 })), 'next');
  reconcileDrafts(rollCall);
  assert.equal(sessionStorage.getItem(draftKey(voting)), null);
  assert.equal(sessionStorage.getItem(draftKey(rollCall)), 'r');
  reconcileDrafts({ ...rollCall, canSubmit: false });
  assert.equal(sessionStorage.getItem(draftKey(rollCall)), null);
  sessionStorage.setItem('presenter_scores', 'legacy');
  sessionStorage.setItem('presenter_step', '2');
  sessionStorage.setItem('unrelated', 'keep');
  clearVotingDrafts();
  assert.deepEqual([...values.entries()], [['unrelated', 'keep']]);
});
test('storage unavailable does not prevent submission preparation or logout', () => {
  Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, get() { throw new Error('blocked'); } });
  assert.doesNotThrow(() => clearVotingDrafts());
  assert.doesNotThrow(() => reconcileDrafts(context()));
});
