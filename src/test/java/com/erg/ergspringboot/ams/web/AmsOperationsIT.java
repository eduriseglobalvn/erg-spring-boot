package com.erg.ergspringboot.ams.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles;
import com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase;
import com.jayway.jsonpath.JsonPath;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * Schools, rooms, contracts, movements, incidents, audits, tasks, depreciation and the admin views on PostgreSQL:
 * permissions per role, finance masking, state rules, resend behaviour and tenant isolation. Drive is a mock; the real
 * client is covered against a stub server in GoogleDriveClientTest.
 */
class AmsOperationsIT extends AdminITBase {

    private static final String T = "ams-ops";
    private static final String BASE = "/api/v1/ams";
    private static final String STAFF = "ams.read,ams.manage";
    private static final String MANAGER = "ams.read,ams.manage,ams.delete,ams.finance";
    private static final String ADMIN = "ams.read,ams.manage,ams.delete,ams.finance,ams.admin";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
    private static final byte[] PDF = "%PDF-1.4 minutes".getBytes();

    @Autowired MockMvc mvc;
    @MockitoBean DriveFiles drive;
    @Autowired org.springframework.cache.CacheManager caches;

    private String school;
    private String room;

    @BeforeEach
    void seed() {
        school = "sch_ops";
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'THCS Trần Phú', ?, 'school', 'active', now(), now())", school, T, school);
        room = "room_ops";
        jdbc.update("insert into ams_rooms (id, tenant_id, school_id, name, seat_count) values (?, ?, ?, 'Phòng máy 1', 40)",
                room, T, school);
        clearSchoolCache();
        when(drive.configured()).thenReturn(true);
        when(drive.upload(any(), any(), any(), any())).thenReturn(new DriveFiles.DriveFile("fid-1", "https://drive.example/fid-1"));
    }

    private void clearSchoolCache() {
        var cache = caches.getCache("organizationEducationUnitEntities");
        if (cache != null) cache.clear();
    }

    /** Plain SQL against rows JPA may have loaded: push pending writes first, drop loaded state after. */
    private void sql(String statement, Object... args) {
        flush();
        jdbc.update(statement, args);
        entityManager.clear();
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B request, String perms) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", "ops-user").header("X-Roles", "ams_staff")
                .header("X-Permissions", perms);
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B json(B request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String categoryId(String code) throws Exception {
        String body = mvc.perform(as(get(BASE + "/categories"), STAFF)).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data[?(@.code=='" + code + "')].id");
        return ids.get(0);
    }

    /** A lot of {@code quantity} PCs at {@code unitCost}; returns the asset ids (all in stock). */
    private List<String> stock(String invoice, int quantity, long unitCost) throws Exception {
        String lot = """
                {"supplier":"Minh Phát","invoiceNo":"%s","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"HP ProDesk","quantity":%d,"unitCost":%d,"warrantyMonths":36}]}"""
                .formatted(invoice, categoryId("PC"), quantity, unitCost);
        String created = mvc.perform(json(as(post(BASE + "/lots"), MANAGER), lot)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String assets = mvc.perform(as(get(BASE + "/assets").param("lotId", JsonPath.<String>read(created, "$.data.id")).param("size", "50"), MANAGER))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(assets, "$.data.items[*].id");
    }

    private String assetCode(String id) throws Exception {
        return JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + id), STAFF)).andReturn().getResponse().getContentAsString(), "$.data.code");
    }

    private String movement(String kind, List<String> ids, String extra) throws Exception {
        String payload = "{\"kind\":\"%s\",\"assetIds\":[\"%s\"]%s}".formatted(kind, String.join("\",\"", ids), extra);
        return mvc.perform(json(as(post(BASE + "/movements"), STAFF), payload)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private void advance(String id, String... statuses) throws Exception {
        for (String s : statuses) {
            mvc.perform(json(as(post(BASE + "/movements/" + id + "/status"), STAFF), "{\"status\":\"" + s + "\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(s));
        }
    }

    private org.springframework.test.web.servlet.ResultActions sign(String id, boolean withMinutes) throws Exception {
        var request = multipart(BASE + "/movements/" + id + "/sign")
                .file(new MockMultipartFile("signature", "sig.png", "image/png", PNG)).param("signerName", "Cô Hạnh");
        if (withMinutes) request.file(new MockMultipartFile("minutes", "bb.pdf", "application/pdf", PDF));
        return mvc.perform(as(request, STAFF));
    }

    // ---- schools and rooms ----

    @Test
    void schoolsListWithTheirFiguresAndRoomsAreManagedByRole() throws Exception {
        mvc.perform(as(get(BASE + "/schools"), STAFF)).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].name").value("THCS Trần Phú")).andExpect(jsonPath("$.data[0].roomCount").value(1))
                .andExpect(jsonPath("$.data[0].onboardState").value("not_started"))
                .andExpect(jsonPath("$.data[0].bookValue").value(nullValue()));
        mvc.perform(as(get(BASE + "/schools/" + school), MANAGER)).andExpect(jsonPath("$.data.bookValue").value(0));
        mvc.perform(as(get(BASE + "/schools/nope"), STAFF)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/schools").header("X-Tenant-ID", "ams-other").header("X-User-ID", "x")
                .header("X-Roles", "ams_staff").header("X-Permissions", MANAGER)).andExpect(jsonPath("$.data", hasSize(0)));
        mvc.perform(as(get(BASE + "/schools"), "timekeeping.self")).andExpect(status().isForbidden());

        String created = mvc.perform(json(as(post(BASE + "/schools/" + school + "/rooms"), STAFF),
                "{\"name\":\"Phòng máy 2\",\"seatCount\":30,\"rows\":5,\"cols\":6}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seats", hasSize(30))).andExpect(jsonPath("$.data.seats[0].state").value("empty"))
                .andReturn().getResponse().getContentAsString();
        String roomId = JsonPath.read(created, "$.data.id");
        mvc.perform(json(as(post(BASE + "/schools/" + school + "/rooms"), STAFF), "{\"name\":\"phòng máy 2\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_ROOM_DUPLICATE"));
        mvc.perform(json(as(post(BASE + "/schools/" + school + "/rooms"), STAFF), "{\"name\":\"X\",\"seatCount\":30,\"rows\":2,\"cols\":2}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE + "/schools/" + school + "/rooms"), STAFF)).andExpect(jsonPath("$.data", hasSize(2)));
        mvc.perform(json(as(patch(BASE + "/rooms/" + roomId), STAFF), "{\"seatCount\":20,\"rows\":4,\"cols\":5}"))
                .andExpect(jsonPath("$.data.seatCount").value(20)).andExpect(jsonPath("$.data.seats", hasSize(20)));

        mvc.perform(as(delete(BASE + "/rooms/" + roomId), STAFF)).andExpect(status().isForbidden());
        mvc.perform(as(delete(BASE + "/rooms/" + roomId), MANAGER)).andExpect(status().isNoContent());
        mvc.perform(as(get(BASE + "/rooms/" + roomId), STAFF)).andExpect(status().isNotFound());
    }

    @Test
    void aRoomWithMachinesCannotBeDeletedOrShrunkBelowTheirSeat() throws Exception {
        String id = stock("R-1", 1, 1000).get(0);
        sql("update ams_assets set school_id = ?, room_id = ?, seat_no = 7, status = 'deployed', label_state = 'paired',"
                + " serial = 'S1' where id = ?", school, room, id);
        entityManager.clear();
        mvc.perform(as(get(BASE + "/rooms/" + room), STAFF)).andExpect(jsonPath("$.data.seats[6].state").value("ok"))
                .andExpect(jsonPath("$.data.seats[6].assetIds[0]").value(id));
        mvc.perform(as(delete(BASE + "/rooms/" + room), MANAGER)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_ROOM_IN_USE"));
        mvc.perform(json(as(patch(BASE + "/rooms/" + room), STAFF), "{\"seatCount\":5,\"rows\":0,\"cols\":0}"))
                .andExpect(status().isConflict());
        mvc.perform(as(get(BASE + "/schools/" + school), STAFF)).andExpect(jsonPath("$.data.onboardState").value("reconciled"))
                .andExpect(jsonPath("$.data.assetCount").value(1));
    }

    // ---- contracts ----

    @Test
    void contractsHideTheFeeWithoutFinanceAndTakeADocument() throws Exception {
        String payload = "{\"kind\":\"rental\",\"schoolId\":\"%s\",\"startDate\":\"2026-02-01\",\"endDate\":\"2027-01-31\",\"monthlyFee\":6500000}"
                .formatted(school);
        mvc.perform(json(as(post(BASE + "/contracts"), STAFF), payload)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors").value("AMS_FINANCE_REQUIRED"));
        String created = mvc.perform(json(as(post(BASE + "/contracts"), MANAGER), payload)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(startsWith("HĐT-2026-"))).andExpect(jsonPath("$.data.status").value("draft"))
                .andExpect(jsonPath("$.data.monthlyFee").value(6500000)).andExpect(jsonPath("$.data.schoolName").value("THCS Trần Phú"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");
        mvc.perform(json(as(post(BASE + "/contracts"), MANAGER), payload)).andExpect(jsonPath("$.data.id").value(id));
        mvc.perform(as(get(BASE + "/contracts"), MANAGER)).andExpect(jsonPath("$.data", hasSize(1)));
        mvc.perform(as(get(BASE + "/contracts"), STAFF)).andExpect(jsonPath("$.data[0].monthlyFee").value(nullValue()));
        mvc.perform(json(as(post(BASE + "/contracts"), STAFF), "{\"kind\":\"sale\",\"schoolId\":\"%s\",\"startDate\":\"2026-09-10\"}".formatted(school)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.code").value(startsWith("HĐM-2026-")));
        mvc.perform(json(as(post(BASE + "/contracts"), STAFF), "{\"kind\":\"gift\",\"schoolId\":\"%s\",\"startDate\":\"2026-09-10\"}".formatted(school)))
                .andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/contracts/" + id), STAFF), "{\"status\":\"active\"}"))
                .andExpect(jsonPath("$.data.status").value("active"));
        mvc.perform(json(as(patch(BASE + "/contracts/" + id), STAFF), "{\"endDate\":\"2026-01-01\"}")).andExpect(status().isBadRequest());

        mvc.perform(as(multipart(BASE + "/contracts/" + id + "/document")
                .file(new MockMultipartFile("file", "scan.pdf", "application/pdf", PDF)), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.documentUrl").value("https://drive.example/fid-1"))
                .andExpect(jsonPath("$.data.documentName").value(endsWith(".pdf")));
        verify(drive).upload(any(), eq("application/pdf"), eq(PDF), eq(YearMonth.of(2026, 11)));
        mvc.perform(as(multipart(BASE + "/contracts/" + id + "/document")
                .file(new MockMultipartFile("file", "x.exe", "application/pdf", "MZ-not-a-pdf".getBytes())), STAFF))
                .andExpect(status().isBadRequest());

        mvc.perform(as(delete(BASE + "/contracts/" + id), STAFF)).andExpect(status().isForbidden());
        mvc.perform(as(delete(BASE + "/contracts/" + id), MANAGER)).andExpect(status().isNoContent());
    }

    @Test
    void aContractDocumentNeedsDriveAndAContractInUseCannotBeDeleted() throws Exception {
        String id = JsonPath.read(mvc.perform(json(as(post(BASE + "/contracts"), STAFF),
                "{\"kind\":\"partnership\",\"schoolId\":\"%s\",\"startDate\":\"2025-05-01\"}".formatted(school)))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        when(drive.upload(any(), any(), any(), any())).thenThrow(
                new AmsException(HttpStatus.SERVICE_UNAVAILABLE, "AMS_DRIVE_NOT_CONFIGURED", "Chưa cấu hình"));
        mvc.perform(as(multipart(BASE + "/contracts/" + id + "/document")
                .file(new MockMultipartFile("file", "scan.pdf", "application/pdf", PDF)), STAFF))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errors").value("AMS_DRIVE_NOT_CONFIGURED"));

        String asset = stock("C-1", 1, 1000).get(0);
        sql("update ams_assets set contract_id = ? where id = ?", id, asset);
        entityManager.clear();
        mvc.perform(as(delete(BASE + "/contracts/" + id), MANAGER)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_CONTRACT_IN_USE"));
        mvc.perform(as(get(BASE + "/contracts/" + id), STAFF)).andExpect(jsonPath("$.data.assetCount").value(1));
    }

    // ---- movements ----

    @Test
    void aHandoverMovesTheAssetsOnlyWhenSignedAndKeepsTheMinutes() throws Exception {
        List<String> ids = stock("M-1", 2, 12_000_000);
        String contract = JsonPath.read(mvc.perform(json(as(post(BASE + "/contracts"), STAFF),
                "{\"kind\":\"partnership\",\"schoolId\":\"%s\",\"startDate\":\"2026-08-25\"}".formatted(school)))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String created = movement("handover", ids, ",\"schoolId\":\"%s\",\"roomId\":\"%s\",\"contractId\":\"%s\"".formatted(school, room, contract));
        String id = JsonPath.read(created, "$.data.id");
        org.junit.jupiter.api.Assertions.assertTrue(JsonPath.<String>read(created, "$.data.code").startsWith("PX-2026-"));
        mvc.perform(as(get(BASE + "/movements/" + id), STAFF)).andExpect(jsonPath("$.data.status").value("draft"))
                .andExpect(jsonPath("$.data.assetCount").value(2)).andExpect(jsonPath("$.data.fromLabel").value("Kho ERG"))
                .andExpect(jsonPath("$.data.toLabel").value("THCS Trần Phú · Phòng máy 1"))
                .andExpect(jsonPath("$.data.schoolId").value(school)).andExpect(jsonPath("$.data.minutesId").value(nullValue()));

        // Nothing moves yet, and the same assets cannot be put in a second open movement (also what a resend hits).
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"));
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), "{\"kind\":\"handover\",\"schoolId\":\"%s\",\"assetIds\":[\"%s\"]}"
                .formatted(school, ids.get(0)))).andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_ASSET_IN_MOVEMENT"));
        sign(id, false).andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_MOVEMENT_STATE"));
        mvc.perform(as(get(BASE + "/tasks"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("install"))
                .andExpect(jsonPath("$.data[0].status").value("todo")).andExpect(jsonPath("$.data[0].refId").value(id));

        advance(id, "pending_approval", "approved");
        mvc.perform(json(as(post(BASE + "/movements/" + id + "/status"), STAFF), "{\"status\":\"approved\"}")).andExpect(status().isOk());
        mvc.perform(json(as(post(BASE + "/movements/" + id + "/status"), STAFF), "{\"status\":\"draft\"}")).andExpect(status().isBadRequest());
        advance(id, "installing");

        // A bad signature image or a minutes PDF with Drive down changes nothing.
        mvc.perform(as(multipart(BASE + "/movements/" + id + "/sign").file(new MockMultipartFile("signature", "s.png", "image/png",
                "not an image".getBytes())).param("signerName", "Cô Hạnh"), STAFF)).andExpect(status().isBadRequest());
        when(drive.configured()).thenReturn(false);
        sign(id, true).andExpect(status().isServiceUnavailable());
        verify(drive, never()).upload(any(), any(), any(), any());
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"));
        when(drive.configured()).thenReturn(true);

        sign(id, true).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("signed"))
                .andExpect(jsonPath("$.data.minutesId").isNotEmpty()).andExpect(jsonPath("$.data.signatureUrl").isNotEmpty());
        sign(id, true).andExpect(status().isConflict());
        verify(drive).upload(org.mockito.ArgumentMatchers.startsWith("BB-2026-"), eq("application/pdf"), eq(PDF), eq(YearMonth.of(2026, 11)));

        for (String assetId : ids) {
            mvc.perform(as(get(BASE + "/assets/" + assetId), STAFF)).andExpect(jsonPath("$.data.status").value("deployed"))
                    .andExpect(jsonPath("$.data.schoolId").value(school)).andExpect(jsonPath("$.data.roomId").value(room))
                    .andExpect(jsonPath("$.data.ownership").value("partnership")).andExpect(jsonPath("$.data.contractId").value(contract))
                    .andExpect(jsonPath("$.data.acceptanceDate").value("2026-11-12"));
        }
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0) + "/events"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("moved"))
                .andExpect(jsonPath("$.data[0].title").value(containsString("THCS Trần Phú")))
                .andExpect(jsonPath("$.data[0].refCode").value(startsWith("PX-2026-")));
        mvc.perform(as(get(BASE + "/minutes"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].movementId").value(id)).andExpect(jsonPath("$.data[0].signerName").value("Cô Hạnh"))
                .andExpect(jsonPath("$.data[0].fileUrl").value("https://drive.example/fid-1"));
        mvc.perform(as(get(BASE + "/tasks"), STAFF)).andExpect(jsonPath("$.data[0].status").value("done"));
        mvc.perform(as(get(BASE + "/movements").param("kind", "handover"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].signatureUrl").value(nullValue()));
        mvc.perform(as(get(BASE + "/movements").param("kind", "recall"), STAFF)).andExpect(jsonPath("$.data", hasSize(0)));

        // Back to stock with a recall; a deployed asset cannot be handed over again.
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), "{\"kind\":\"handover\",\"schoolId\":\"%s\",\"assetIds\":[\"%s\"]}"
                .formatted(school, ids.get(0)))).andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_ASSET_STATE"));
        String recall = JsonPath.read(movement("recall", List.of(ids.get(0)), ""), "$.data.id");
        advance(recall, "pending_approval", "approved");
        sign(recall, false).andExpect(status().isOk()).andExpect(jsonPath("$.data.fromLabel").value("THCS Trần Phú"))
                .andExpect(jsonPath("$.data.toLabel").value("Kho ERG"));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"))
                .andExpect(jsonPath("$.data.schoolId").value(nullValue())).andExpect(jsonPath("$.data.roomId").value(nullValue()));
    }

    @Test
    void transferLendAndCancelFollowTheirOwnRules() throws Exception {
        List<String> ids = stock("M-2", 2, 1000);
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('sch_ops2', ?, 'TH Kim Đồng', 'sch_ops2', 'school', 'active', now(), now())", T);
        clearSchoolCache();
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), "{\"kind\":\"transfer\",\"schoolId\":\"%s\",\"assetIds\":[\"%s\"]}"
                .formatted(school, ids.get(0)))).andExpect(status().isConflict());

        String lend = JsonPath.read(movement("lend", List.of(ids.get(0)), ",\"toName\":\"Nguyễn Thị Lan\""), "$.data.id");
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), "{\"kind\":\"lend\",\"assetIds\":[\"%s\"]}".formatted(ids.get(1))))
                .andExpect(status().isBadRequest());
        advance(lend, "pending_approval", "approved");
        sign(lend, false).andExpect(status().isOk()).andExpect(jsonPath("$.data.toLabel").value("Nguyễn Thị Lan"));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.status").value("lent"))
                .andExpect(jsonPath("$.data.ownerUserName").value("Nguyễn Thị Lan"));

        // Deploy the other one by hand, then transfer it to the second school.
        sql("update ams_assets set status = 'deployed', school_id = ?, acceptance_date = '2026-01-10' where id = ?", school, ids.get(1));
        entityManager.clear();
        String transfer = JsonPath.read(movement("transfer", List.of(ids.get(1)), ",\"schoolId\":\"sch_ops2\""), "$.data.id");
        mvc.perform(as(get(BASE + "/movements/" + transfer), STAFF)).andExpect(jsonPath("$.data.fromLabel").value("THCS Trần Phú"))
                .andExpect(jsonPath("$.data.toLabel").value("TH Kim Đồng"));
        advance(transfer, "cancelled");
        mvc.perform(json(as(post(BASE + "/movements/" + transfer + "/status"), STAFF), "{\"status\":\"approved\"}")).andExpect(status().isConflict());
        sign(transfer, false).andExpect(status().isConflict());
        String again = JsonPath.read(movement("transfer", List.of(ids.get(1)), ",\"schoolId\":\"sch_ops2\""), "$.data.id");
        advance(again, "pending_approval", "approved");
        sign(again, false).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.schoolId").value("sch_ops2"))
                .andExpect(jsonPath("$.data.acceptanceDate").value("2026-01-10"));

        mvc.perform(get(BASE + "/movements").header("X-Tenant-ID", "ams-other").header("X-User-ID", "x").header("X-Roles", "ams_staff")
                .header("X-Permissions", MANAGER)).andExpect(jsonPath("$.data", hasSize(0)));
        mvc.perform(get(BASE + "/movements/" + lend).header("X-Tenant-ID", "ams-other").header("X-User-ID", "x").header("X-Roles", "ams_staff")
                .header("X-Permissions", MANAGER)).andExpect(status().isNotFound());
    }

    // ---- incidents, dashboard, tasks ----

    @Test
    void incidentsRunTheirCourseAndFeedTheDashboardAndTheTaskList() throws Exception {
        String asset = stock("I-1", 1, 1000).get(0);
        String payload = "{\"assetId\":\"%s\",\"title\":\"Máy không lên nguồn\",\"severity\":\"high\",\"photoCount\":2}".formatted(asset);
        String created = mvc.perform(json(as(post(BASE + "/incidents"), STAFF), payload)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(startsWith("SC-2026-"))).andExpect(jsonPath("$.data.status").value("open"))
                .andExpect(jsonPath("$.data.source").value("staff")).andExpect(jsonPath("$.data.assetCode").value(startsWith("ERG-PC-")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");
        mvc.perform(json(as(post(BASE + "/incidents"), STAFF), payload)).andExpect(jsonPath("$.data.id").value(id));
        mvc.perform(as(get(BASE + "/incidents"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)));
        mvc.perform(as(get(BASE + "/dashboard"), STAFF)).andExpect(jsonPath("$.data.openIncidents").value(1));
        mvc.perform(as(get(BASE + "/tasks"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("incident"))
                .andExpect(jsonPath("$.data[0].status").value("todo"));
        mvc.perform(json(as(post(BASE + "/incidents"), STAFF), "{\"assetId\":\"nope\",\"title\":\"x\"}")).andExpect(status().isNotFound());
        mvc.perform(json(as(post(BASE + "/incidents"), STAFF), "{\"assetId\":\"%s\",\"title\":\"x\",\"severity\":\"huge\"}".formatted(asset)))
                .andExpect(status().isBadRequest());

        mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"assigneeName\":\"Vũ Trọng Nghĩa\"}"))
                .andExpect(jsonPath("$.data.status").value("assigned")).andExpect(jsonPath("$.data.assigneeName").value("Vũ Trọng Nghĩa"));
        mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"status\":\"in_progress\"}")).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/assets/" + asset), STAFF)).andExpect(jsonPath("$.data.status").value("in_repair"));
        mvc.perform(as(get(BASE + "/incidents").param("status", "in_progress"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)));
        mvc.perform(as(get(BASE + "/incidents").param("status", "bogus"), STAFF)).andExpect(status().isBadRequest());

        mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"status\":\"resolved\"}"))
                .andExpect(jsonPath("$.data.status").value("resolved"));
        mvc.perform(as(get(BASE + "/assets/" + asset), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"));
        mvc.perform(as(get(BASE + "/assets/" + asset + "/events"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("repaired"))
                .andExpect(jsonPath("$.data[1].kind").value("incident"));
        mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"status\":\"open\"}")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_INCIDENT_CLOSED"));
        mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"status\":\"resolved\"}")).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/dashboard"), STAFF)).andExpect(jsonPath("$.data.openIncidents").value(0));

        String taskId = JsonPath.read(mvc.perform(as(get(BASE + "/tasks"), STAFF)).andExpect(jsonPath("$.data[0].status").value("done"))
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        mvc.perform(json(as(patch(BASE + "/tasks/" + taskId), STAFF), "{\"status\":\"doing\"}")).andExpect(jsonPath("$.data.status").value("doing"));
        mvc.perform(json(as(patch(BASE + "/tasks/" + taskId), STAFF), "{\"status\":\"later\"}")).andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/tasks/nope"), STAFF), "{\"status\":\"done\"}")).andExpect(status().isNotFound());
        mvc.perform(json(as(post(BASE + "/incidents"), "ams.read"), payload)).andExpect(status().isForbidden());
    }

    // ---- audits ----

    @Test
    void anAuditRoundCountsFoundExtraAndMissingAndIgnoresResentScans() throws Exception {
        List<String> ids = stock("A-1", 3, 1000);
        sql("update ams_assets set status = 'deployed', school_id = ?, room_id = ? where id in (?, ?)", school, room, ids.get(0), ids.get(1));
        entityManager.clear();
        String payload = "{\"schoolId\":\"%s\",\"dueDate\":\"2026-12-05\"}".formatted(school);
        String round = mvc.perform(json(as(post(BASE + "/audit-rounds"), STAFF), payload)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("planned")).andExpect(jsonPath("$.data.expected").value(2))
                .andExpect(jsonPath("$.data.code").value(startsWith("KK-2026-"))).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(round, "$.data.id");
        mvc.perform(json(as(post(BASE + "/audit-rounds"), STAFF), payload)).andExpect(jsonPath("$.data.id").value(id));
        mvc.perform(json(as(post(BASE + "/audit-rounds"), STAFF), "{\"schoolId\":\"nope\",\"dueDate\":\"2026-12-05\"}")).andExpect(status().isNotFound());

        String scan = "{\"roundId\":\"%s\",\"roomId\":\"%s\",\"assetCode\":\"%s\"}";
        for (int i = 0; i < 2; i++) {
            mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, room, assetCode(ids.get(0)).toLowerCase())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("in_progress"))
                    .andExpect(jsonPath("$.data.found").value(1)).andExpect(jsonPath("$.data.extra").value(0));
        }
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, room, assetCode(ids.get(2)))))
                .andExpect(jsonPath("$.data.found").value(1)).andExpect(jsonPath("$.data.extra").value(1));
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, room, "UNKNOWN-1")))
                .andExpect(jsonPath("$.data.extra").value(2)).andExpect(jsonPath("$.data.missing").value(0));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0) + "/events"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("audited"));
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, "nope", "X"))).andExpect(status().isBadRequest());
        sql("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('sch_other', ?, 'THCS Khác', 'sch_other', 'school', 'active', now(), now())", T);
        sql("insert into ams_rooms (id, tenant_id, school_id, name, seat_count) values ('room_other', ?, 'sch_other', 'P2', 10)", T);
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, "room_other", "X"))).andExpect(status().isBadRequest());

        mvc.perform(as(post(BASE + "/audit-rounds/" + id + "/finish"), STAFF)).andExpect(jsonPath("$.data.status").value("done"))
                .andExpect(jsonPath("$.data.missing").value(1));
        mvc.perform(as(post(BASE + "/audit-rounds/" + id + "/finish"), STAFF)).andExpect(jsonPath("$.data.missing").value(1));
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), scan.formatted(id, room, assetCode(ids.get(1)))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_AUDIT_ROUND_DONE"));
        mvc.perform(as(get(BASE + "/audit-rounds"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].schoolName").value("THCS Trần Phú")).andExpect(jsonPath("$.data[0].dueDate").value("2026-12-05"));
        mvc.perform(as(get(BASE + "/tasks"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("audit")).andExpect(jsonPath("$.data[0].status").value("done"));
    }

    // ---- depreciation ----

    @Test
    void depreciationNeedsFinanceAndAClosedPeriodIsFrozen() throws Exception {
        String asset = stock("D-1", 1, 12_000_000).get(0);
        sql("update ams_assets set status = 'deployed', school_id = ?, acceptance_date = '2026-08-15' where id = ?", school, asset);
        entityManager.clear();
        mvc.perform(as(get(BASE + "/depreciation/2026-11"), STAFF)).andExpect(status().isForbidden());
        mvc.perform(as(post(BASE + "/depreciation/2026-11/close"), STAFF)).andExpect(status().isForbidden());

        // Starts the month after the handover: September, October, November = 3 x 333,333.
        mvc.perform(as(get(BASE + "/depreciation/2026-11"), MANAGER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.closed").value(false)).andExpect(jsonPath("$.data.summary.period").value("2026-11"))
                .andExpect(jsonPath("$.data.summary.totalCost").value(12_000_000)).andExpect(jsonPath("$.data.summary.accumulated").value(999_999))
                .andExpect(jsonPath("$.data.summary.bookValue").value(11_000_001)).andExpect(jsonPath("$.data.summary.thisMonth").value(333_333))
                .andExpect(jsonPath("$.data.rows", hasSize(1))).andExpect(jsonPath("$.data.rows[0].monthly").value(333_333))
                .andExpect(jsonPath("$.data.rows[0].schoolName").value("THCS Trần Phú")).andExpect(jsonPath("$.data.rows[0].categoryName").value("Máy tính để bàn"));
        mvc.perform(as(get(BASE + "/depreciation/2026-08"), MANAGER)).andExpect(jsonPath("$.data.rows", hasSize(0)));
        mvc.perform(as(get(BASE + "/depreciation/2027-01"), MANAGER)).andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE + "/depreciation/2026-13"), MANAGER)).andExpect(status().isBadRequest());

        mvc.perform(as(post(BASE + "/depreciation/2026-11/close"), MANAGER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.closed").value(true)).andExpect(jsonPath("$.data.summary.accumulated").value(999_999));
        mvc.perform(as(get(BASE + "/assets/" + asset + "/events"), STAFF)).andExpect(jsonPath("$.data[0].kind").value("depreciated"));

        sql("update ams_assets set cost = 1, acceptance_date = '2020-01-01' where id = ?", asset);
        entityManager.clear();
        mvc.perform(as(get(BASE + "/depreciation/2026-11"), MANAGER)).andExpect(jsonPath("$.data.summary.closed").value(true))
                .andExpect(jsonPath("$.data.summary.totalCost").value(12_000_000)).andExpect(jsonPath("$.data.rows[0].cost").value(12_000_000))
                .andExpect(jsonPath("$.data.rows[0].accumulated").value(999_999));
        mvc.perform(as(post(BASE + "/depreciation/2026-11/close"), MANAGER)).andExpect(jsonPath("$.data.summary.totalCost").value(12_000_000));
        mvc.perform(as(get(BASE + "/depreciation/2026-10"), MANAGER)).andExpect(jsonPath("$.data.summary.closed").value(false))
                .andExpect(jsonPath("$.data.summary.totalCost").value(1));
        org.junit.jupiter.api.Assertions.assertEquals(1, jdbc.queryForObject(
                "select count(*) from ams_depreciation_periods where tenant_id = ?", Integer.class, T));
    }

    // ---- admin ----

    @Test
    void theActivityLogIsForAdminsOnlyAndFiltersByActorAndDate() throws Exception {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values ('ops-user', ?, 'ops@example.test', 'Phạm Thu Hằng', 'active', now(), now())", T);
        mvc.perform(json(as(post(BASE + "/schools/" + school + "/rooms"), STAFF), "{\"name\":\"Phòng máy 9\"}")).andExpect(status().isOk());
        mvc.perform(json(as(post(BASE + "/contracts"), STAFF), "{\"kind\":\"sale\",\"schoolId\":\"%s\",\"startDate\":\"2026-09-10\"}".formatted(school)))
                .andExpect(status().isOk());

        mvc.perform(as(get(BASE + "/activity-log"), MANAGER)).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE + "/activity-log"), STAFF)).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE + "/activity-log"), ADMIN)).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items", hasSize(2))).andExpect(jsonPath("$.data.items[?(@.action=='contract.create')].targetType").value("contract"))
                .andExpect(jsonPath("$.data.items[?(@.action=='room.create')].actorName").value("Phạm Thu Hằng"))
                .andExpect(jsonPath("$.data.items[0].actorId").value("ops-user")).andExpect(jsonPath("$.data.items[0].summary").isNotEmpty())
                .andExpect(jsonPath("$.data.items[0].at").isNotEmpty());
        mvc.perform(as(get(BASE + "/activity-log").param("actor", "thu hằng").param("size", "1"), ADMIN)).andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items", hasSize(1)));
        mvc.perform(as(get(BASE + "/activity-log").param("actor", "ops-user"), ADMIN)).andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(as(get(BASE + "/activity-log").param("actor", "somebody else"), ADMIN)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(as(get(BASE + "/activity-log").param("from", "2026-11-12").param("to", "2026-11-12"), ADMIN)).andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(as(get(BASE + "/activity-log").param("from", "2026-11-13"), ADMIN)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(as(get(BASE + "/activity-log").param("to", "2026-11-11"), ADMIN)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(as(get(BASE + "/activity-log").param("from", "yesterday"), ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/activity-log").header("X-Tenant-ID", "ams-other").header("X-User-ID", "x").header("X-Roles", "ams_manager")
                .header("X-Permissions", ADMIN)).andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void roleUsersAndSheetLinksAreForAdminsOnly() throws Exception {
        for (String[] u : new String[][] {{"u-admin", "An Admin", "role_super_admin"}, {"u-mgr", "Bình Manager", "role_ams_manager"},
                {"u-staff", "Cường Staff", "role_ams_staff"}, {"u-both", "Dũng Both", "role_ams_staff"}}) {
            jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                    + " values (?, ?, ?, ?, 'active', now(), now())", u[0], T, u[0] + "@example.test", u[1]);
            jdbc.update("insert into user_roles (user_id, role_id) values (?, ?)", u[0], u[2]);
        }
        jdbc.update("insert into user_roles (user_id, role_id) values ('u-both', 'role_ams_manager')");
        mvc.perform(as(get(BASE + "/role-users"), MANAGER)).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE + "/role-users"), ADMIN)).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(4)))
                .andExpect(jsonPath("$.data[0].name").value("An Admin")).andExpect(jsonPath("$.data[0].role").value("admin"))
                .andExpect(jsonPath("$.data[0].email").value("u-admin@example.test")).andExpect(jsonPath("$.data[0].schoolNames", hasSize(0)))
                .andExpect(jsonPath("$.data[?(@.id=='u-both')].role").value("manager"))
                .andExpect(jsonPath("$.data[?(@.id=='u-staff')].role").value("it_staff"));

        mvc.perform(as(get(BASE + "/sheet-links"), MANAGER)).andExpect(status().isForbidden());
        mvc.perform(json(as(post(BASE + "/sheet-links"), MANAGER), "{}")).andExpect(status().isForbidden());
        mvc.perform(json(as(post(BASE + "/sheet-links"), ADMIN), "{\"title\":\"Sổ\",\"url\":\"https://evil.example/x\"}")).andExpect(status().isBadRequest());
        String link = mvc.perform(json(as(post(BASE + "/sheet-links"), ADMIN),
                "{\"title\":\"Sổ tài sản\",\"url\":\"https://docs.google.com/spreadsheets/d/abc\",\"tabs\":[\"Tài sản\",\"Trường\"],\"schedule\":\"Hằng ngày 06:00\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.tabs[1]").value("Trường")).andExpect(jsonPath("$.data.lastStatus").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(as(get(BASE + "/sheet-links"), ADMIN)).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].schedule").value("Hằng ngày 06:00"));
        mvc.perform(as(delete(BASE + "/sheet-links/" + JsonPath.read(link, "$.data.id")), ADMIN)).andExpect(status().isNoContent());
        mvc.perform(as(get(BASE + "/sheet-links"), ADMIN)).andExpect(jsonPath("$.data", hasSize(0)));
    }

    // ---- public qr ----

    @Test
    void thePublicQrPageIsRateLimitedPerAddress() throws Exception {
        String token = JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + stock("Q-1", 1, 1000).get(0)), STAFF)).andReturn()
                .getResponse().getContentAsString(), "$.data.qrToken");
        org.springframework.test.web.servlet.request.RequestPostProcessor from = r -> {
            r.setRemoteAddr("203.0.113.77");
            return r;
        };
        for (int i = 0; i < 60; i++) mvc.perform(get(BASE + "/public/qr/" + token).with(from)).andExpect(status().isOk());
        mvc.perform(get(BASE + "/public/qr/" + token).with(from)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errors").value("AMS_RATE_LIMITED"));
        mvc.perform(get(BASE + "/public/qr/" + token)).andExpect(status().isOk());
    }

    private static org.hamcrest.Matcher<String> endsWith(String suffix) {
        return org.hamcrest.Matchers.endsWith(suffix);
    }
}
