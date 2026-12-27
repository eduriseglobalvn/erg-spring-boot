// Tells the teachers' Zalo group what was fixed or changed, and whether it is on the live site yet.
// Same file in erg-system and erg-spring-boot. The text is the "## Tin cho giáo viên" section of a pull request, and it is
// sent only when the pull request carries the label below, which goes on after the owner approved that text.
//   node scripts/teacher-notice.mjs merged <pr>         a pull request reached dev: "chờ lên trang thật"
//   node scripts/teacher-notice.mjs live <from> <to>    production went from one commit to another: "đã lên trang thật"
// Env: GH_TOKEN, GITHUB_REPOSITORY, ZALO_BOT_TOKEN, ZALO_LMS_CHAT_ID. Without the Zalo pair it says so and sends nothing.
import { pathToFileURL } from "node:url";

export const LABEL = "bao-giao-vien";
const PENDING = "🛠 ĐÃ SỬA XONG, CHỜ LÊN TRANG THẬT";
const LIVE = "✅ ĐÃ LÊN TRANG THẬT";
const ZALO_MAX = 2000; // sendMessage takes 1-2000 characters

/** The text under "## Tin cho giáo viên", up to the next heading of that level or a horizontal rule. */
export function teacherNote(body) {
  const lines = (body ?? "").normalize("NFC").replace(/<!--[\s\S]*?-->/g, "").split(/\r?\n/);
  const start = lines.findIndex((line) => /^##\s+Tin cho giáo viên\s*$/i.test(line));
  if (start < 0) return "";
  const rest = lines.slice(start + 1);
  const end = rest.findIndex((line) => /^(#{1,2}\s|---+\s*$)/.test(line));
  return (end < 0 ? rest : rest.slice(0, end)).join("\n")
    .replace(/\*\*/g, "").replace(/^\s*[-*] /gm, "• ").replace(/\n{3,}/g, "\n\n").trim();
}

/** Pull request numbers in a list of commits: GitHub's merge commits and squash commits (a hand-written "(#1)" is an issue). */
export function pullNumbers(commits) {
  const found = commits.map(({ commit }) => {
    const title = commit.message.split("\n")[0];
    const squash = commit.committer?.email === "noreply@github.com" && title.match(/ \(#(\d+)\)$/);
    return Number((title.match(/^Merge pull request #(\d+) from /) ?? squash)?.[1]);
  });
  return [...new Set(found.filter(Boolean))];
}

/** One message when everything fits, else several; a note is cut only when it is longer than a whole message. */
export function messages(head, notes) {
  const room = ZALO_MAX - head.length - 2;
  const parts = [];
  for (const note of notes.flatMap((text) => text.match(new RegExp(`[\\s\\S]{1,${room}}`, "g")) ?? [])) {
    const last = parts.at(-1);
    if (last !== undefined && last.length + 2 + note.length <= room) parts[parts.length - 1] = `${last}\n\n${note}`;
    else parts.push(note);
  }
  return parts.map((part) => `${head}\n\n${part}`);
}

export async function run([mode, ...args], env, request = fetch) {
  const repo = `https://api.github.com/repos/${env.GITHUB_REPOSITORY}`;
  const github = async (path) => {
    const response = await request(`${repo}${path}`, { headers: { accept: "application/vnd.github+json", authorization: `Bearer ${env.GH_TOKEN}` } });
    if (!response.ok) throw new Error(`GitHub ${path}: HTTP ${response.status}`);
    return response.json();
  };
  const compare = (from, to) => github(`/compare/${from}...${to}?per_page=100`);

  let numbers;
  let head = LIVE;
  if (mode === "merged") {
    numbers = [Number(args[0])];
  } else if (mode === "live") {
    // shortcut: the compare API gives 100 commits here, follow its pages when a release is ever larger
    numbers = pullNumbers((await compare(args[0], args[1])).commits);
  } else {
    throw new Error("usage: teacher-notice.mjs merged <pr> | live <from> <to>");
  }

  const notes = [];
  for (const number of numbers) {
    const pull = await github(`/pulls/${number}`);
    if (!pull.merged || !pull.labels.some((label) => label.name === LABEL)) continue;
    const note = teacherNote(pull.body);
    if (!note) throw new Error(`PR #${number} has the label ${LABEL} but no "## Tin cho giáo viên" section`);
    notes.push(note);
    // The label can come after the release: then the change is already on main.
    if (mode === "merged" && !["behind", "identical"].includes((await compare("main", pull.merge_commit_sha)).status)) head = PENDING;
  }
  if (!notes.length) return "No approved teacher notice.";
  if (!env.ZALO_BOT_TOKEN || !env.ZALO_LMS_CHAT_ID) return "ZALO_BOT_TOKEN or ZALO_LMS_CHAT_ID is not set: nothing sent.";

  for (const text of messages(head, notes)) {
    let answer;
    try {
      const response = await request(`https://bot-api.zaloplatforms.com/bot${env.ZALO_BOT_TOKEN}/sendMessage`, {
        method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ chat_id: env.ZALO_LMS_CHAT_ID, text }),
      });
      answer = await response.json();
    } catch {
      throw new Error("Zalo did not answer"); // the original error may hold the URL, and with it the token
    }
    if (!answer.ok) throw new Error(`Zalo refused the message: ${answer.error_code} ${answer.description}`);
  }
  return `Sent ${notes.length} notice(s).`;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  run(process.argv.slice(2), process.env).then(console.log, (error) => {
    console.log(`::error::${error.message}`);
    process.exitCode = 1;
  });
}
