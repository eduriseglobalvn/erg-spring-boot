import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';

// S6 (erg-system#660): an ordinary school day. One VU = one student who opens the home screen (the five reads the
// frontend sends together), sometimes opens PET and the leaderboard again, and hands in one assignment in the middle of
// the visit. PET, wallet, rank and leaderboard were the most expensive reads on production, and a hand-in is what makes
// them stale. Run load/fixtures/seed-season-history.sql first: without months of work these reads look free.
// Seed fixture: student n is in class ceil(n/18), tenant ceil(n/450); see erg-exam-session.js.
const isSmoke = __ENV.SMOKE === 'true';
const vus = Number(__ENV.VUS || 200);
const rampSeconds = Number(__ENV.RAMP_SECONDS || 60);
const visits = Number(__ENV.VISITS || 5);
const thinkSeconds = Number(__ENV.THINK_S || 20);
const handIn = __ENV.HAND_IN !== 'false';

const graphqlErrors = new Rate('graphql_errors');
const submitted = new Counter('home_submit_acknowledged');

export const options = {
  scenarios: {
    home: {
      executor: 'per-vu-iterations',
      vus: isSmoke ? 1 : vus,
      iterations: 1,
      maxDuration: `${rampSeconds + visits * thinkSeconds * 2 + 300}s`,
    },
  },
  // Smoke keeps only error thresholds: a cold JVM is not a latency sample.
  thresholds: isSmoke ? { http_req_failed: ['rate<0.01'], graphql_errors: ['rate<0.01'] } : {
    'http_req_duration{name:dashboard}': ['p(95)<500'],
    'http_req_duration{name:rank}': ['p(95)<300'],
    'http_req_duration{name:pet}': ['p(95)<300'],
    'http_req_duration{name:wallet}': ['p(95)<300'],
    'http_req_duration{name:leaderboard}': ['p(95)<500'],
    'http_req_duration{name:submit}': ['p(95)<800', 'p(99)<1500'],
    'http_req_failed{name:submit}': ['rate<0.001'],
    http_req_failed: ['rate<0.01'],
    graphql_errors: ['rate<0.01'],
  },
};

const base = __ENV.BASE_URL || 'http://localhost:8080';
// Slots 01-02 hold the submission-burst attempts, 03 is the exam script's default; the season history closes 04..40.
const assignmentSlot = __ENV.ASSIGNMENT_SLOT || '03';
const studentOffset = Number(__ENV.STUDENT_OFFSET || 0);
function pad(value, width) { return String(value).padStart(width, '0'); }

// The operations of erg-system src/features/elearning, field for field.
const operations = {
  dashboard: `query ElearningStudentDashboard($input: StudentDashboardInput) { elearning { studentDashboard(input: $input) { tenantId viewer { userId
    tenantId accountType accessLevel } profile { userId studentId studentCode fullName email schoolId academicClassId status updatedAt
    leaderboardEnabled className schoolName } summary { enrolledCourseCount activeAssignmentCount pendingActionCount generatedAt scoreSummary {
    completedAttemptCount attemptedAssignmentCount passedAttemptCount averagePercent bestPercent } } courses { id title status progressPercent
    updatedAt } assignments { id quizId title status dueAt scorePercent bestScorePercent resultsAvailableAt assignedAt startAt submittedAt
    subjectName teacherName questionCount estimatedMinutes kind answeredCount score maxScore totalQuestions correctCount attemptCount onTime
    minutesBeforeDue xpReward closed handedIn retakeGranted } nextActions { id kind label targetId dueAt } announcements { id title content
    pinned publishedAt updatedAt } assignmentsHasMore } } }`,
  rank: `query ElearningMyRank($tenantId: String) { elearning { myRank(tenantId: $tenantId) { tierKey division lp inSeries seriesWins seriesLosses
    seriesGamesLeft seriesGames challenger grandmaster gradeRank gradeSize shieldRemaining placementRemaining placementWins nextReset { startsOn
    name announcement } events { id title note startsAt endsAt multiplier kind species } season { key label startsOn endsOn } recentChanges { id
    delta reasons { reason delta } assignmentId assignmentTitle at lpAfter tierKey division kind run correctCount questionCount retryPct tierPct
    } pendingMove { id kind fromKey fromDivision toKey toDivision at } paused } } }`,
  pet: `query ElearningMyPet($tenantId: String) { elearning { myPet(tenantId: $tenantId) { ...StudentPetFields } } } fragment StudentPetFields on
    StudentPet { warmth hatchWarmth firstPick paused hatched hatchedAt species name growth stage stageFrom nextStageAt bonusPct seeds fullness
    sad hatchStats { onTime averageScore early } recent { id kind assignmentId assignmentTitle warmthDelta growthDelta seedsDelta bonusPct at
    streak } streak streakDays hungryDays leftPet { species name stage days at } eggElement eggRarity eggs { ...PetEggFields } restingPet {
    species name growth stage } answerBank collected } fragment PetEggFields on PetEgg { id element rarity warmth need incubating climbs }`,
  wallet: `query ElearningMyWallet($tenantId: String) { elearning { myWallet(tenantId: $tenantId) { ...StudentWalletFields } } } fragment
    StudentWalletFields on StudentWallet { coins gems earnedToday dailyCap owned worn recent { id kind assignmentTitle item coinsDelta gemsDelta
    at } }`,
  leaderboard: `query ElearningStudentClassLeaderboard($input: StudentClassLeaderboardInput) { elearning { studentClassLeaderboard(input: $input) { classId
    className enabled period scope periodEndsAt viewerHidden me { rank size xp gradeRank gradeSize xpToNextRank nextRankName } entries { rank
    studentId studentName xp streakDays rankChange isViewer rankDelta submittedInPeriod xpToday tierKey division frameKey hidden challenger
    grandmaster lp standing } } } }`,
  rankChanges: `query ElearningAssignmentRankChanges($assignmentId: String!, $tenantId: String) { elearning { assignmentRankChanges(assignmentId:
    $assignmentId, tenantId: $tenantId) { id delta reasons { reason delta } assignmentId assignmentTitle at lpAfter tierKey division kind run
    correctCount questionCount retryPct tierPct } } }`,
};

function request(name, headers, variables) {
  return ['POST', `${base}/api/v1/graphql`, JSON.stringify({ operationName: operations[name].match(/^query (\w+)/)[1], query: operations[name], variables }), { headers, tags: { name } }];
}

function verify(name, response) {
  let body = {};
  try { body = response.json(); } catch (_) { body = {}; }
  const ok = response.status === 200 && !body.errors && Boolean(body?.data?.elearning);
  graphqlErrors.add(!ok);
  check(response, { [`${name} loads`]: () => ok });
}

/** The browser sends the home screen's reads together, so they compete for the same student's facts. */
function load(names, headers, variables = {}) {
  const responses = http.batch(names.map((name) => request(name, headers, variables[name] || {})));
  names.forEach((name, index) => verify(name, responses[index]));
}

function doAssignment(headers, runId, classNumber, tenantNumber) {
  const assignmentId = `seed-assignment-${pad(classNumber, 4)}-${assignmentSlot}`;
  const quizId = `seed-quiz-${pad(tenantNumber, 2)}`;
  const pkg = http.get(`${base}/api/v1/lms/quizzes/${quizId}/package?assignmentId=${assignmentId}`, { headers, tags: { name: 'package' } });
  const packageId = pkg.status === 200 ? pkg.json('data.id') : null;
  const packageHash = pkg.status === 200 ? pkg.json('data.contentHash') : null;
  if (!check(pkg, { 'package loads': () => Boolean(packageId && packageHash) })) return;
  const start = http.post(`${base}/api/v1/lms/attempts`, JSON.stringify({ assignmentId, quizId, packageId, packageHash }),
    { headers: { ...headers, 'X-Idempotency-Key': `${runId}-start` }, tags: { name: 'start' } });
  const attemptId = start.status === 200 ? start.json('data.id') : null;
  if (!check(start, { 'attempt starts': () => Boolean(attemptId) })) return;
  sleep(isSmoke ? 1 : thinkSeconds);
  const answers = {};
  for (let question = 1; question <= 50; question += 1) answers[`runtime-${tenantNumber}-${question}`] = { choiceId: Math.random() < 0.8 ? 'a' : 'b' };
  const submitKey = `${runId}-submit`;
  const submit = http.post(`${base}/api/v1/lms/attempts/${attemptId}/submit`, JSON.stringify({ answers, packageHash, idempotencyKey: submitKey }),
    { headers: { ...headers, 'X-Idempotency-Key': submitKey }, tags: { name: 'submit' } });
  if (check(submit, { 'submission acknowledged': (r) => r.status === 200 })) submitted.add(1);
  sleep(2); // The result screen asks for the XP of this hand-in once the background job has had time to write it.
  load(['rankChanges'], headers, { rankChanges: { assignmentId } });
}

export default function () {
  const studentNumber = ((__VU - 1 + studentOffset) % 4500) + 1;
  const tenantNumber = Math.floor((studentNumber - 1) / 450) + 1;
  const classNumber = Math.floor((studentNumber - 1) / 18) + 1;
  const headers = {
    Authorization: `Bearer ${__ENV.ACCESS_TOKEN || `erg-load-seed-student-${pad(studentNumber, 5)}`}`,
    'Content-Type': 'application/json',
    'X-Tenant-ID': __ENV.TENANT_ID || `seed-tenant-${pad(tenantNumber, 2)}`,
  };
  const runId = `${__ENV.RUN_ID || 'k6-home'}-${__VU}`;
  const rounds = isSmoke ? 2 : visits;
  if (!isSmoke) sleep(Math.random() * rampSeconds);
  for (let visit = 0; visit < rounds; visit += 1) {
    load(['dashboard', 'rank', 'pet', 'wallet', 'leaderboard'], headers);
    if (handIn && visit === Math.floor(rounds / 2)) doAssignment(headers, runId, classNumber, tenantNumber);
    sleep(isSmoke ? 1 : thinkSeconds * (0.5 + Math.random()));
    if (visit % 2 === 1) load(['pet', 'wallet'], headers);
  }
}
