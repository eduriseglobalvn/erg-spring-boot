import assert from "node:assert/strict";
import test from "node:test";

import { LABEL, messages, pullNumbers, run, teacherNote } from "./teacher-notice.mjs";

const BODY = "## What\ncode\n\n## Tin cho giáo viên\r\n<!-- nháp -->\n**Lỗi số 12** đã sửa.\n- Nộp bài được rồi\n\n## Checks\nok";
const env = { GH_TOKEN: "g", GITHUB_REPOSITORY: "o/r", ZALO_BOT_TOKEN: "SECRET", ZALO_LMS_CHAT_ID: "lms" };

function fake({ pulls = {}, commits = [], status = "ahead", zalo = { ok: true } }) {
  const sent = [];
  const request = async (url, init) => {
    if (url.includes("zaloplatforms")) {
      sent.push(JSON.parse(init.body));
      return { ok: true, json: async () => zalo };
    }
    const number = url.match(/\/pulls\/(\d+)$/)?.[1];
    return { ok: true, json: async () => (number ? pulls[number] : { commits, status }) };
  };
  return { request, sent };
}
const pull = (over = {}) => ({ body: BODY, labels: [{ name: LABEL }], merge_commit_sha: "m", merged: true, ...over });

test("reads only the teachers' section, as plain text", () => {
  assert.equal(teacherNote(BODY), "Lỗi số 12 đã sửa.\n• Nộp bài được rồi");
  assert.equal(teacherNote("## What\nx"), "");
  assert.equal(teacherNote(null), "");
  assert.equal(teacherNote("## Tin cho giáo viên\nA\n\n---\n_footer_"), "A");
});

test("finds merged pull requests, not issue numbers in hand-written commits", () => {
  const commit = (message, email = "a@b") => ({ commit: { committer: { email }, message } });
  assert.deepEqual(pullNumbers([
    commit("Merge pull request #5 from o/x\n\ntitle"), commit("feat: a (#6)", "noreply@github.com"), commit("fix: b (#7)"),
    commit("feat: a (#6)", "noreply@github.com"),
  ]), [5, 6]);
});

test("splits only what does not fit in one Zalo message", () => {
  assert.deepEqual(messages("H", ["a", "b"]), ["H\n\na\n\nb"]);
  const long = messages("H", ["x".repeat(1500), "y".repeat(1500), "z".repeat(4000)]);
  assert.ok(long.length >= 4 && long.every((text) => text.length <= 2000));
  assert.equal(long.join("").match(/z/g).length, 4000);
});

test("merged into dev says it is not live yet; already on main says it is", async () => {
  const dev = fake({ pulls: { 9: pull() } });
  await run(["merged", "9"], env, dev.request);
  assert.equal(dev.sent[0].chat_id, "lms");
  assert.match(dev.sent[0].text, /CHỜ LÊN TRANG THẬT\n\nLỗi số 12/);
  const main = fake({ pulls: { 9: pull() }, status: "behind" });
  await run(["merged", "9"], env, main.request);
  assert.match(main.sent[0].text, /^✅ ĐÃ LÊN TRANG THẬT/);
});

test("a release sends the approved notices only", async () => {
  const commits = [1, 2].map((n) => ({ commit: { message: `Merge pull request #${n} from o/x` } }));
  const f = fake({ commits, pulls: { 1: pull(), 2: pull({ body: "## Tin cho giáo viên\nchưa duyệt", labels: [] }) } });
  await run(["live", "a", "b"], env, f.request);
  assert.equal(f.sent.length, 1);
  assert.doesNotMatch(f.sent[0].text, /chưa duyệt/);
});

test("sends nothing without a group, and reports a refusal without the token", async () => {
  const f = fake({ pulls: { 9: pull() } });
  assert.match(await run(["merged", "9"], { ...env, ZALO_LMS_CHAT_ID: "" }, f.request), /nothing sent/);
  assert.equal(f.sent.length, 0);
  const refused = fake({ pulls: { 9: pull() }, zalo: { description: "not permitted", error_code: 422, ok: false } });
  await assert.rejects(run(["merged", "9"], env, refused.request), (e) => /422/.test(e.message) && !/SECRET/.test(e.message));
});
