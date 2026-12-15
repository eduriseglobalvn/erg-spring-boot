package com.erg.ergspringboot.ams.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** The asset API end to end on PostgreSQL: permissions, finance masking, lots, pairing, onboarding, tenant isolation. */
class AmsControllerIT extends AdminITBase {

    private static final String T = "ams-it";
    private static final String BASE = "/api/v1/ams";
    private static final String STAFF = "ams.read,ams.manage";
    private static final String MANAGER = "ams.read,ams.manage,ams.delete,ams.finance";

    @Autowired MockMvc mvc;

    private String school;
    private String room;

    @BeforeEach
    void seed() {
        school = "sch_ams_it";
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'THCS Trần Phú', ?, 'school', 'active', now(), now())", school, T, school);
        room = "room_ams_it";
        jdbc.update("insert into ams_rooms (id, tenant_id, school_id, name, seat_count) values (?, ?, ?, 'Phòng máy 1', 40)",
                room, T, school);
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B request, String perms) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", "ams-user").header("X-Roles", "ams_staff")
                .header("X-Permissions", perms);
    }

    private String categoryId(String code) throws Exception {
        String body = mvc.perform(as(get(BASE + "/categories"), STAFF)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data[?(@.code=='" + code + "')].id");
        return ids.get(0);
    }

    private String createLot(String invoice, int quantity) throws Exception {
        String json = """
                {"supplier":"Minh Phát","invoiceNo":"%s","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"HP ProDesk 400 G9","quantity":%d,"unitCost":12150000,"warrantyMonths":36}]}"""
                .formatted(invoice, categoryId("PC"), quantity);
        return mvc.perform(as(post(BASE + "/lots").contentType(MediaType.APPLICATION_JSON).content(json), MANAGER))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private List<String> assetIdsOfLot(String lotId) throws Exception {
        String body = mvc.perform(as(get(BASE + "/assets").param("lotId", lotId).param("size", "50"), MANAGER))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.items[*].id");
    }

    @Test
    void categoriesAreSeededOnFirstReadAndNeedReadPermission() throws Exception {
        mvc.perform(as(get(BASE + "/categories"), "ams.read")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(6))).andExpect(jsonPath("$.data[0].depreciationMonths").isNumber());
        mvc.perform(as(get(BASE + "/categories"), "timekeeping.self")).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/categories")).andExpect(status().is4xxClientError());
    }

    @Test
    void aLotBooksEveryUnitIntoStockAndAResendIsTheSameLot() throws Exception {
        String lot = createLot("0001284", 3);
        String lotId = JsonPath.read(lot, "$.data.id");
        org.junit.jupiter.api.Assertions.assertEquals("PN-2026-001", JsonPath.<String>read(lot, "$.data.code"));
        org.junit.jupiter.api.Assertions.assertEquals(3 * 12_150_000L, ((Number) JsonPath.read(lot, "$.data.totalCost")).longValue());

        mvc.perform(as(get(BASE + "/assets").param("lotId", lotId), MANAGER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3)).andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(25)).andExpect(jsonPath("$.data.items[0].status").value("in_stock"))
                .andExpect(jsonPath("$.data.items[0].code").value("ERG-PC-0001"))
                .andExpect(jsonPath("$.data.items[0].lotCode").value("PN-2026-001"))
                .andExpect(jsonPath("$.data.items[0].warrantyUntil").value("2029-03-20"))
                .andExpect(jsonPath("$.data.items[0].cost").value(12150000));

        String again = createLot("0001284", 3);
        org.junit.jupiter.api.Assertions.assertEquals(lotId, JsonPath.<String>read(again, "$.data.id"));
        org.junit.jupiter.api.Assertions.assertEquals(3, assetIdsOfLot(lotId).size());

        String other = """
                {"supplier":"Minh Phát","invoiceNo":"0001284","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"Khác","quantity":1}]}""".formatted(categoryId("PC"));
        mvc.perform(as(post(BASE + "/lots").contentType(MediaType.APPLICATION_JSON).content(other), STAFF))
                .andExpect(status().isConflict());

        String changedWarranty = """
                {"supplier":"Minh Phát","invoiceNo":"0001284","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"HP ProDesk 400 G9","quantity":3,"unitCost":12150000,"warrantyMonths":12}]}"""
                .formatted(categoryId("PC"));
        mvc.perform(as(post(BASE + "/lots").contentType(MediaType.APPLICATION_JSON).content(changedWarranty), MANAGER))
                .andExpect(status().isConflict());
    }

    @Test
    void moneyIsHiddenWithoutFinanceAndCannotBeWrittenWithoutIt() throws Exception {
        String lotId = JsonPath.read(createLot("0000731", 2), "$.data.id");
        mvc.perform(as(get(BASE + "/assets").param("lotId", lotId), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].cost").value(nullValue()))
                .andExpect(jsonPath("$.data.items[0].bookValue").value(nullValue()));
        mvc.perform(as(get(BASE + "/lots/" + lotId), STAFF)).andExpect(jsonPath("$.data.totalCost").value(nullValue()))
                .andExpect(jsonPath("$.data.lines[0].unitCost").value(nullValue()));
        mvc.perform(as(get(BASE + "/dashboard"), STAFF)).andExpect(jsonPath("$.data.bookValue").value(nullValue()))
                .andExpect(jsonPath("$.data.assetTotal").value(2));
        mvc.perform(as(get(BASE + "/dashboard"), MANAGER)).andExpect(jsonPath("$.data.bookValue").isNumber());

        String ids = String.join("\",\"", assetIdsOfLot(lotId));
        String withCost = "{\"assetIds\":[\"%s\"],\"changes\":{\"cost\":1}}".formatted(ids);
        mvc.perform(as(post(BASE + "/assets/bulk").contentType(MediaType.APPLICATION_JSON).content(withCost), STAFF))
                .andExpect(status().isForbidden());
        mvc.perform(as(post(BASE + "/assets/bulk").contentType(MediaType.APPLICATION_JSON).content(withCost), MANAGER))
                .andExpect(status().isOk());
    }

    @Test
    void bulkEditIsAllOrNothingAndWritesHistory() throws Exception {
        String lotId = JsonPath.read(createLot("0000900", 2), "$.data.id");
        List<String> ids = assetIdsOfLot(lotId);
        String ok = "{\"assetIds\":[\"%s\",\"%s\"],\"changes\":{\"ownership\":\"partnership\",\"note\":\"Lô thử\"}}"
                .formatted(ids.get(0), ids.get(1));
        mvc.perform(as(post(BASE + "/assets/bulk").contentType(MediaType.APPLICATION_JSON).content(ok), STAFF))
                .andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.ownership").value("partnership"))
                .andExpect(jsonPath("$.data.note").value("Lô thử"));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1) + "/events"), STAFF)).andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].kind").value("edited")).andExpect(jsonPath("$.data[1].kind").value("created"));

        String missing = "{\"assetIds\":[\"%s\",\"nope\"],\"changes\":{\"ownership\":\"rental\"}}".formatted(ids.get(0));
        mvc.perform(as(post(BASE + "/assets/bulk").contentType(MediaType.APPLICATION_JSON).content(missing), STAFF))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.ownership").value("partnership"));
        String bad = "{\"assetIds\":[\"%s\"],\"changes\":{\"ownership\":\"gifted\"}}".formatted(ids.get(0));
        mvc.perform(as(post(BASE + "/assets/bulk").contentType(MediaType.APPLICATION_JSON).content(bad), STAFF))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pairingAddsTheSerialOnceAndRefusesADuplicate() throws Exception {
        String lotId = JsonPath.read(createLot("0000901", 2), "$.data.id");
        List<String> ids = assetIdsOfLot(lotId);
        String code = JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andReturn().getResponse()
                .getContentAsString(), "$.data.code");
        String body = "{\"assetCode\":\"%s\",\"serial\":\"4CE3251K7B\"}".formatted(code);
        for (int i = 0; i < 2; i++) {
            mvc.perform(as(post(BASE + "/labels/pair").contentType(MediaType.APPLICATION_JSON).content(body), STAFF))
                    .andExpect(status().isOk());
        }
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.serial").value("4CE3251K7B"))
                .andExpect(jsonPath("$.data.labelState").value("paired"));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0) + "/events"), STAFF)).andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].kind").value("label_paired"));

        String other = JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andReturn().getResponse()
                .getContentAsString(), "$.data.code");
        mvc.perform(as(post(BASE + "/labels/pair").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assetCode\":\"%s\",\"serial\":\"4ce3251k7b\"}".formatted(other)), STAFF)).andExpect(status().isConflict());
        mvc.perform(as(post(BASE + "/labels/pair").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assetCode\":\"%s\",\"serial\":\"OTHER\"}".formatted(code)), STAFF)).andExpect(status().isConflict());
    }

    @Test
    void aPrintJobCountsPairedLabels() throws Exception {
        String lotId = JsonPath.read(createLot("0000902", 2), "$.data.id");
        List<String> ids = assetIdsOfLot(lotId);
        String job = mvc.perform(as(post(BASE + "/print-jobs").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assetIds\":[\"%s\",\"%s\"],\"order\":\"code\"}".formatted(ids.get(0), ids.get(1))), STAFF))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.labelCount").value(2))
                .andExpect(jsonPath("$.data.pairedCount").value(0)).andReturn().getResponse().getContentAsString();
        String jobId = JsonPath.read(job, "$.data.id");
        String code = JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andReturn().getResponse()
                .getContentAsString(), "$.data.code");
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andExpect(jsonPath("$.data.labelState").value("printed"));
        mvc.perform(as(post(BASE + "/labels/pair").contentType(MediaType.APPLICATION_JSON)
                .content("{\"assetCode\":\"%s\",\"serial\":\"S-1\"}".formatted(code)), STAFF)).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/print-jobs/" + jobId), STAFF)).andExpect(jsonPath("$.data.pairedCount").value(1))
                .andExpect(jsonPath("$.data.labelCount").value(2)).andExpect(jsonPath("$.data.code").value("IT-2026-001"));
        mvc.perform(as(get(BASE + "/print-jobs"), STAFF)).andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void deleteNeedsItsOwnPermissionAndRefusesDeployedAssets() throws Exception {
        String lotId = JsonPath.read(createLot("0000903", 1), "$.data.id");
        String id = assetIdsOfLot(lotId).get(0);
        mvc.perform(as(delete(BASE + "/assets/" + id), STAFF)).andExpect(status().isForbidden());
        jdbc.update("update ams_assets set status = 'deployed' where id = ?", id);
        entityManager.clear();
        mvc.perform(as(delete(BASE + "/assets/" + id), MANAGER)).andExpect(status().isConflict());
        jdbc.update("update ams_assets set status = 'in_stock' where id = ?", id);
        entityManager.clear();
        mvc.perform(as(delete(BASE + "/assets/" + id), MANAGER)).andExpect(status().isNoContent());
        mvc.perform(as(get(BASE + "/assets/" + id), MANAGER)).andExpect(status().isNotFound());
    }

    @Test
    void patchCannotMoveAnAssetOutOfStockWithoutAMovement() throws Exception {
        String id = assetIdsOfLot(JsonPath.read(createLot("0000904", 1), "$.data.id")).get(0);
        mvc.perform(as(patch(BASE + "/assets/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"deployed\"}"), STAFF)).andExpect(status().isConflict());
        mvc.perform(as(patch(BASE + "/assets/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"in_repair\",\"model\":\"HP ProDesk 600\"}"), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("in_repair")).andExpect(jsonPath("$.data.model").value("HP ProDesk 600"));
    }

    @Test
    void qrLookupWorksByTokenAndCodeAndThePublicPageIsMinimal() throws Exception {
        String id = assetIdsOfLot(JsonPath.read(createLot("0000905", 1), "$.data.id")).get(0);
        String asset = mvc.perform(as(get(BASE + "/assets/" + id), STAFF)).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(asset, "$.data.qrToken");
        String code = JsonPath.read(asset, "$.data.code");
        mvc.perform(as(get(BASE + "/qr/" + token), STAFF)).andExpect(jsonPath("$.data.id").value(id));
        mvc.perform(as(get(BASE + "/qr/" + code), STAFF)).andExpect(jsonPath("$.data.id").value(id));
        mvc.perform(as(get(BASE + "/qr/unknown"), STAFF)).andExpect(status().isNotFound());

        mvc.perform(get(BASE + "/public/qr/" + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(code)).andExpect(jsonPath("$.data.model").value("HP ProDesk 400 G9"))
                .andExpect(jsonPath("$.data.cost").doesNotExist()).andExpect(jsonPath("$.data.qrToken").doesNotExist());
        mvc.perform(get(BASE + "/public/qr/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void anotherTenantSeesNothing() throws Exception {
        String id = assetIdsOfLot(JsonPath.read(createLot("0000906", 1), "$.data.id")).get(0);
        mvc.perform(get(BASE + "/assets/" + id).header("X-Tenant-ID", "ams-other").header("X-User-ID", "x")
                .header("X-Roles", "ams_staff").header("X-Permissions", MANAGER)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/assets").header("X-Tenant-ID", "ams-other").header("X-User-ID", "x")
                .header("X-Roles", "ams_staff").header("X-Permissions", MANAGER)).andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void filtersSearchBySchoolNameAndPaginate() throws Exception {
        String body = onboardBody("[{\"model\":\"Dell P2422H\",\"serial\":\"MH-1\",\"categoryId\":\"%s\",\"seatNo\":1},"
                + "{\"model\":\"Dell P2422H\",\"serial\":\"MH-2\",\"categoryId\":\"%s\",\"seatNo\":2}]", categoryId("MH"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(body), STAFF))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.created").value(2));
        mvc.perform(as(get(BASE + "/assets").param("q", "trần phú").param("size", "1"), STAFF))
                .andExpect(jsonPath("$.data.total").value(2)).andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].schoolName").value("THCS Trần Phú"))
                .andExpect(jsonPath("$.data.items[0].roomName").value("Phòng máy 1"));
        mvc.perform(as(get(BASE + "/assets").param("q", "mh-2"), STAFF)).andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(as(get(BASE + "/assets").param("schoolId", school).param("roomId", room).param("status", "deployed"), STAFF))
                .andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(as(get(BASE + "/assets").param("status", "lost"), STAFF)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(as(get(BASE + "/assets").param("warranty", "none"), STAFF)).andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(as(get(BASE + "/assets").param("warranty", "bogus"), STAFF)).andExpect(status().isBadRequest());
    }

    @Test
    void onboardingBooksMachinesAndResendingCreatesNothingNew() throws Exception {
        String body = onboardBody("[{\"model\":\"HP ProDesk\",\"serial\":\"SN-A\",\"categoryId\":\"%s\",\"seatNo\":5},"
                + "{\"model\":\"HP ProDesk\",\"serial\":null,\"categoryId\":\"%s\",\"seatNo\":6}]", categoryId("PC"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(body), STAFF))
                .andExpect(jsonPath("$.data.created").value(2)).andExpect(jsonPath("$.data.skipped").value(0));
        // The serial-less row cannot be recognised again, but its seat is now taken.
        String again = onboardBody("[{\"model\":\"HP ProDesk\",\"serial\":\"SN-A\",\"categoryId\":\"%s\",\"seatNo\":5}]",
                categoryId("PC"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(again), STAFF))
                .andExpect(jsonPath("$.data.created").value(0)).andExpect(jsonPath("$.data.skipped").value(1));
        String clash = onboardBody("[{\"model\":\"HP\",\"serial\":\"SN-B\",\"categoryId\":\"%s\",\"seatNo\":6}]", categoryId("PC"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(clash), STAFF))
                .andExpect(status().isConflict());
        String farSeat = onboardBody("[{\"model\":\"HP\",\"serial\":\"SN-C\",\"categoryId\":\"%s\",\"seatNo\":41}]", categoryId("PC"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(farSeat), STAFF))
                .andExpect(status().isBadRequest());
        mvc.perform(as(get(BASE + "/dashboard"), STAFF)).andExpect(jsonPath("$.data.deployed").value(2))
                .andExpect(jsonPath("$.data.schoolsOnboarded").value(1)).andExpect(jsonPath("$.data.schoolsTotal").value(1));
    }

    @Test
    void aRoomScanFillsMissingSerialsAndListsMachinesNobodyReported() throws Exception {
        String body = onboardBody("[{\"model\":\"HP\",\"serial\":\"SN-1\",\"categoryId\":\"%s\",\"seatNo\":1},"
                + "{\"model\":\"HP\",\"serial\":null,\"categoryId\":\"%s\",\"seatNo\":2},"
                + "{\"model\":\"HP\",\"serial\":\"SN-3\",\"categoryId\":\"%s\",\"seatNo\":3}]", categoryId("PC"));
        mvc.perform(as(post(BASE + "/onboard").contentType(MediaType.APPLICATION_JSON).content(body), STAFF)).andExpect(status().isOk());
        String session = mvc.perform(as(post(BASE + "/capture-sessions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"schoolId\":\"%s\",\"roomId\":\"%s\"}".formatted(school, room)), STAFF))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.roomName").value("Phòng máy 1"))
                .andExpect(jsonPath("$.data.code").value(org.hamcrest.Matchers.startsWith("TP-PM1-")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(session, "$.data.id");
        mvc.perform(as(post(BASE + "/capture-sessions/" + id + "/rows").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hostName\":\"PM1-01\",\"serial\":\"SN-1\"}"), STAFF)).andExpect(status().isOk());
        mvc.perform(as(post(BASE + "/capture-sessions/" + id + "/rows").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hostName\":\"PM1-02\",\"serial\":\"SN-2\"}"), STAFF)).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/capture-sessions/" + id), STAFF)).andExpect(jsonPath("$.data.rows", hasSize(3)))
                .andExpect(jsonPath("$.data.rows[0].result").value("match"))
                .andExpect(jsonPath("$.data.rows[1].result").value("filled"))
                .andExpect(jsonPath("$.data.rows[2].result").value("pending"))
                .andExpect(jsonPath("$.data.rows[2].seatNo").value(3));
        org.junit.jupiter.api.Assertions.assertEquals("SN-2",
                jdbc.queryForObject("select serial from ams_assets where tenant_id = ? and seat_no = 2", String.class, T));
    }

    private List<String> printBlank(int count) throws Exception {
        String body = mvc.perform(as(post(BASE + "/labels/blank").contentType(MediaType.APPLICATION_JSON)
                .content("{\"count\":" + count + "}"), STAFF)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokens");
    }

    private String fromLabelBody(String serial, String accessories) throws Exception {
        return "{\"categoryId\":\"%s\",\"model\":\"HP ProDesk 400 G9\",\"serial\":\"%s\",\"schoolId\":\"%s\",\"roomId\":\"%s\",\"seatNo\":7,\"accessories\":%s}"
                .formatted(categoryId("PC"), serial, school, room, accessories);
    }

    private org.springframework.test.web.servlet.ResultActions createFromLabel(String token, String body, String perms) throws Exception {
        return mvc.perform(as(post(BASE + "/labels/" + token + "/asset").contentType(MediaType.APPLICATION_JSON).content(body), perms));
    }

    private void expectLookup(String token, String state) throws Exception {
        mvc.perform(as(get(BASE + "/labels/" + token), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value(state));
    }

    @Test
    void blankLabelsPrintRequestedCount() throws Exception {
        String body = mvc.perform(as(post(BASE + "/labels/blank").contentType(MediaType.APPLICATION_JSON).content("{\"count\":3}"), STAFF))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.batchCode").isNotEmpty())
                .andExpect(jsonPath("$.data.tokens", hasSize(3))).andReturn().getResponse().getContentAsString();
        List<String> tokens = JsonPath.read(body, "$.data.tokens");
        org.junit.jupiter.api.Assertions.assertEquals(3, tokens.stream().distinct().count());
        for (String bad : new String[] {"0", "501"}) {
            mvc.perform(as(post(BASE + "/labels/blank").contentType(MediaType.APPLICATION_JSON).content("{\"count\":" + bad + "}"), STAFF))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void lookupReportsBlankLinkedUnknown() throws Exception {
        String token = printBlank(1).get(0);
        expectLookup(token, "blank");
        String lotId = JsonPath.read(createLot("0002001", 1), "$.data.id");
        String asset = mvc.perform(as(get(BASE + "/assets/" + assetIdsOfLot(lotId).get(0)), STAFF))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(as(get(BASE + "/labels/" + JsonPath.<String>read(asset, "$.data.qrToken")), STAFF))
                .andExpect(jsonPath("$.data.state").value("linked"))
                .andExpect(jsonPath("$.data.assetCode").value(JsonPath.<String>read(asset, "$.data.code")));
        expectLookup("khong-ton-tai-0123456789", "unknown");
    }

    @Test
    void createAssetFromBlankLabel() throws Exception {
        String token = printBlank(1).get(0);
        createFromLabel(token, fromLabelBody("SN-L1", "[{\"kind\":\"monitor\",\"serial\":\"MON-1\"},{\"kind\":\"mouse\"}]"), STAFF)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.qrToken").value(token))
                .andExpect(jsonPath("$.data.labelState").value("paired")).andExpect(jsonPath("$.data.cost").value(nullValue()))
                .andExpect(jsonPath("$.data.status").value("deployed")).andExpect(jsonPath("$.data.ownership").value("unassigned"))
                .andExpect(jsonPath("$.data.accessories", hasSize(2)));
        expectLookup(token, "linked");
    }

    @Test
    void secondCreateOnSameLabelConflicts() throws Exception {
        String token = printBlank(1).get(0);
        createFromLabel(token, fromLabelBody("SN-L2", "[]"), STAFF).andExpect(status().isOk());
        createFromLabel(token, fromLabelBody("SN-L3", "[]").replace("\"seatNo\":7", "\"seatNo\":8"), STAFF)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_LABEL_LINKED"));
    }

    @Test
    void duplicateSerialLeavesLabelBlank() throws Exception {
        String first = printBlank(1).get(0);
        createFromLabel(first, fromLabelBody("SN-DUP", "[]"), STAFF).andExpect(status().isOk());
        String second = printBlank(1).get(0);
        createFromLabel(second, fromLabelBody("sn-dup", "[]").replace("\"seatNo\":7", "\"seatNo\":9"), STAFF)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_SERIAL_DUPLICATE"));
        expectLookup(second, "blank");
    }

    @Test
    void publicPageHidesBlankLabel() throws Exception {
        mvc.perform(get(BASE + "/public/qr/" + printBlank(1).get(0))).andExpect(status().isNotFound());
    }

    @Test
    void staffCanCreateButNotDelete() throws Exception {
        String token = printBlank(1).get(0);
        String body = createFromLabel(token, fromLabelBody("SN-L4", "[]"), STAFF).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        mvc.perform(as(delete(BASE + "/assets/" + JsonPath.<String>read(body, "$.data.id")), STAFF))
                .andExpect(status().isForbidden());
    }

    private String onboardBody(String rowsFormat, String categoryId) {
        String rows = rowsFormat.replace("%s", categoryId);
        return "{\"schoolId\":\"%s\",\"roomId\":\"%s\",\"handoverDate\":\"2026-11-01\",\"rows\":%s}".formatted(school, room, rows);
    }
}
