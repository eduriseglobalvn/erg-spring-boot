import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate } from 'k6/metrics';

// S7 (erg-system#660): staff open "Giao bài" for CLASSES classes at once while students are online. The old screen sent
// one classWorkspace per class and that burst once used up every database connection; the new one sends one classRosters.
// ROSTER=workspace replays the old burst, for a before/after comparison on the same data. ASSIGN=true also creates one
// assignment per class. Run at the same time as erg-student-home.js and watch that script's latencies too.
// Seed fixture: admin n is in tenant ceil(n/5), which has 25 classes.
const isSmoke = __ENV.SMOKE === 'true';
const classCount = Math.min(25, Number(__ENV.CLASSES || 25));
const oldScreen = __ENV.ROSTER === 'workspace';
const assign = __ENV.ASSIGN === 'true';
const pauseSeconds = Number(__ENV.PAUSE_S || 10);

const graphqlErrors = new Rate('graphql_errors');

export const options = {
  scenarios: {
    teacherAssign: isSmoke ? {
      executor: 'shared-iterations', vus: 1, iterations: 1, maxDuration: '1m',
    } : {
      executor: 'constant-vus', vus: Number(__ENV.VUS || 10), duration: __ENV.DURATION || '2m', gracefulStop: '30s',
    },
  },
  thresholds: isSmoke ? { http_req_failed: ['rate<0.01'], graphql_errors: ['rate<0.01'] } : {
    'http_req_duration{name:rosters}': ['p(95)<800'],
    http_req_failed: ['rate<0.01'],
    graphql_errors: ['rate<0.01'],
  },
};

const student = `id schoolId academicClassId studentCode fullName username authUserId email status updatedAt averagePercent
  completedAssignmentCount currentAssignmentTitle currentAttemptStatus loginDisabled withdrawalRequestedAt withdrawalReason`;
const rostersQuery = `query LmsClassRosters($classIds: [ID!]!, $includeProgress: Boolean) {
  lms { classRosters(classIds: $classIds, includeProgress: $includeProgress) { id schoolId name grade students { ${student} } } } }`;
const workspaceQuery = `query LmsClassWorkspace($input: ClassWorkspaceInput!) {
  lms { classWorkspace(input: $input) { classInfo { id schoolId name grade studentCount assignmentCount }
    scoreSummary { completedAttemptCount attemptedStudentCount averagePercent bestPercent }
    riskSummary { missingOverdueStudentCount lowScoreStudentCount inactiveStudentCount }
    students { items { ${student} } totalItems } assignments { items { id title status dueAt } totalItems } } } }`;

const base = __ENV.BASE_URL || 'http://localhost:8080';
function pad(value, width) { return String(value).padStart(width, '0'); }

function verify(name, response) {
  let body = {};
  try { body = response.json(); } catch (_) { body = {}; }
  const ok = response.status === 200 && !body.errors && Boolean(body?.data?.lms);
  graphqlErrors.add(!ok);
  check(response, { [`${name} load`]: () => ok });
}

export default function () {
  const adminNumber = ((__VU - 1) % 50) + 1;
  const tenantNumber = Math.floor((adminNumber - 1) / 5) + 1;
  const headers = {
    Authorization: `Bearer ${__ENV.ACCESS_TOKEN || `erg-load-seed-admin-${pad(adminNumber, 5)}`}`,
    'Content-Type': 'application/json',
    'X-Tenant-ID': __ENV.TENANT_ID || `seed-tenant-${pad(tenantNumber, 2)}`,
  };
  const classIds = Array.from({ length: classCount }, (_, index) => `seed-class-${pad((tenantNumber - 1) * 25 + index + 1, 4)}`);
  const graphql = (name, query, variables) => ['POST', `${base}/api/v1/graphql`, JSON.stringify({ operationName: query.match(/^query (\w+)/)[1], query, variables }), { headers, tags: { name } }];

  if (oldScreen) {
    http.batch(classIds.map((classId) => graphql('workspace', workspaceQuery, { input: { classId, page: 0, size: 50 } })))
      .forEach((response) => verify('workspace', response));
  } else {
    verify('rosters', http.batch([graphql('rosters', rostersQuery, { classIds, includeProgress: false })])[0]);
  }

  if (assign) {
    classIds.forEach((classId, index) => {
      const created = http.post(`${base}/api/v1/lms/assignments`, JSON.stringify({
        title: `Load assignment ${__VU}-${__ITER}`, classId, recipientMode: 'class', studentIds: [], copies: 1, kind: 'training',
        quizIds: [`seed-quiz-${pad(tenantNumber, 2)}`], dueAt: new Date(Date.now() + 5 * 86400000).toISOString(),
      }), { headers: { ...headers, 'X-Idempotency-Key': `${__ENV.RUN_ID || 'k6-assign'}-${__VU}-${__ITER}-${index}` }, tags: { name: 'assign' } });
      check(created, { 'assignment created': (r) => r.status === 200 || r.status === 201 });
    });
  }
  sleep(isSmoke ? 1 : pauseSeconds);
}
