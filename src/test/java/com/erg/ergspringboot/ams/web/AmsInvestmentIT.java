package com.erg.ergspringboot.ams.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.ams.internal.drive.DriveFiles;
import com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * Money per school and what keeps it honest: lost, retired and sold machines leave the books, status by hand cannot
 * move a machine, repairs carry their cost, and machines tied to open paperwork or closed periods cannot be deleted.
 */
class AmsInvestmentIT extends AdminITBase {

    private static final String T = "ams-invest";
    private static final String BASE = "/api/v1/ams";
    private static final String STAFF = "ams.read,ams.manage";
    private static final String MANAGER = "ams.read,ams.manage,ams.delete,ams.finance";
    private static final String ADMIN = "ams.read,ams.manage,ams.delete,ams.finance,ams.admin";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

    @Autowired MockMvc mvc;
    @MockitoBean DriveFiles drive;
    @Autowired org.springframework.cache.CacheManager caches;

    private String school;
    private String room;

    @BeforeEach
    void seed() {
        school = "sch_invest";
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'THCS Lê Lợi', ?, 'school', 'active', now(), now())", school, T, school);
        room = "room_invest";
        jdbc.update("insert into ams_rooms (id, tenant_id, school_id, name, seat_count) values (?, ?, ?, 'Phòng máy 1', 40)",
                room, T, school);
        var cache = caches.getCache("organizationEducationUnitEntities");
        if (cache != null) cache.clear();
        when(drive.configured()).thenReturn(true);
    }

    private void sql(String statement, Object... args) {
        flush();
        jdbc.update(statement, args);
        entityManager.clear();
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B request, String perms) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", "invest-user").header("X-Roles", "ams_staff")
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

    /** A lot of {@code quantity} machines bought 20/03/2026 at {@code unitCost}; returns the asset ids (in stock). */
    private List<String> stock(String invoice, String category, int quantity, long unitCost) throws Exception {
        String lot = """
                {"supplier":"Minh Phát","invoiceNo":"%s","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"HP ProDesk","quantity":%d,"unitCost":%d,"warrantyMonths":36}]}"""
                .formatted(invoice, categoryId(category), quantity, unitCost);
        String created = mvc.perform(json(as(post(BASE + "/lots"), MANAGER), lot)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String assets = mvc.perform(as(get(BASE + "/assets").param("lotId", JsonPath.<String>read(created, "$.data.id"))
                .param("size", "50"), MANAGER)).andReturn().getResponse().getContentAsString();
        return JsonPath.read(assets, "$.data.items[*].id");
    }

    private String contract(String kind, String status, long fee) throws Exception {
        return JsonPath.read(mvc.perform(json(as(post(BASE + "/contracts"), MANAGER),
                "{\"kind\":\"%s\",\"schoolId\":\"%s\",\"startDate\":\"2026-01-01\",\"status\":\"%s\",\"monthlyFee\":%d}"
                        .formatted(kind, school, status, fee))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private String draft(String kind, List<String> ids, String extra) throws Exception {
        String payload = "{\"kind\":\"%s\",\"assetIds\":[\"%s\"]%s}".formatted(kind, String.join("\",\"", ids), extra);
        return JsonPath.read(mvc.perform(json(as(post(BASE + "/movements"), STAFF), payload)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    /** Creates, approves and signs: the assets have moved when this returns. */
    private void move(String kind, List<String> ids, String extra) throws Exception {
        String id = draft(kind, ids, extra);
        for (String s : List.of("pending_approval", "approved")) {
            mvc.perform(json(as(post(BASE + "/movements/" + id + "/status"), STAFF), "{\"status\":\"" + s + "\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(as(multipart(BASE + "/movements/" + id + "/sign")
                .file(new MockMultipartFile("signature", "sig.png", "image/png", PNG)).param("signerName", "Cô Hạnh"), STAFF))
                .andExpect(status().isOk());
    }

    private void setStatus(String asset, String value, int expected) throws Exception {
        mvc.perform(json(as(patch(BASE + "/assets/" + asset), STAFF), "{\"status\":\"" + value + "\"}"))
                .andExpect(status().is(expected));
    }

    @Test
    void investmentIsSummedPerSchoolAndDisposedMachinesLeaveTheBooks() throws Exception {
        List<String> ids = stock("V-1", "PC", 3, 36_000_000);
        String rental = contract("rental", "active", 2_000_000);
        move("handover", ids.subList(0, 2), ",\"schoolId\":\"%s\",\"roomId\":\"%s\",\"contractId\":\"%s\"".formatted(school, room, rental));

        mvc.perform(as(get(BASE + "/investment"), STAFF)).andExpect(status().isForbidden());
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total.assetCount").value(3)).andExpect(jsonPath("$.data.total.cost").value(108_000_000))
                .andExpect(jsonPath("$.data.stock.assetCount").value(1)).andExpect(jsonPath("$.data.stock.cost").value(36_000_000))
                .andExpect(jsonPath("$.data.monthlyFee").value(2_000_000))
                .andExpect(jsonPath("$.data.schools", hasSize(1)))
                .andExpect(jsonPath("$.data.schools[0].schoolId").value(school))
                .andExpect(jsonPath("$.data.schools[0].figures.assetCount").value(2))
                .andExpect(jsonPath("$.data.schools[0].figures.cost").value(72_000_000))
                .andExpect(jsonPath("$.data.schools[0].monthlyFee").value(2_000_000))
                .andExpect(jsonPath("$.data.schools[0].paybackMonths").value(36))
                .andExpect(jsonPath("$.data.categories[0].figures.assetCount").value(3))
                .andExpect(jsonPath("$.data.years[0].year").value(2026)).andExpect(jsonPath("$.data.years[0].cost").value(108_000_000));
        mvc.perform(as(get(BASE + "/schools/" + school), MANAGER)).andExpect(jsonPath("$.data.cost").value(72_000_000))
                .andExpect(jsonPath("$.data.monthlyFee").value(2_000_000));
        mvc.perform(as(get(BASE + "/schools/" + school), STAFF)).andExpect(jsonPath("$.data.cost").value(nullValue()))
                .andExpect(jsonPath("$.data.monthlyFee").value(nullValue()));
        mvc.perform(as(get(BASE + "/contracts/" + rental), MANAGER)).andExpect(jsonPath("$.data.assetCost").value(72_000_000))
                .andExpect(jsonPath("$.data.assetBookValue").value(notNullValue()));
        mvc.perform(as(get(BASE + "/dashboard"), MANAGER)).andExpect(jsonPath("$.data.cost").value(108_000_000));

        // A repair with its cost shows up on the school; the amount is money, so only for who may read costs.
        String lost = ids.get(0);
        String incident = JsonPath.read(mvc.perform(json(as(post(BASE + "/incidents"), STAFF),
                "{\"assetId\":\"%s\",\"title\":\"Hỏng nguồn\"}".formatted(lost))).andReturn().getResponse().getContentAsString(), "$.data.id");
        // The technician closes the incident but may not enter what it cost; the manager adds that, also afterwards.
        mvc.perform(json(as(patch(BASE + "/incidents/" + incident), STAFF),
                "{\"status\":\"resolved\",\"repairCost\":500000,\"resolution\":\"Thay nguồn mới\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.errors").value("AMS_FINANCE_REQUIRED"));
        mvc.perform(json(as(patch(BASE + "/incidents/" + incident), STAFF),
                "{\"status\":\"resolved\",\"resolution\":\"Thay nguồn mới\"}"))
                .andExpect(jsonPath("$.data.resolution").value("Thay nguồn mới")).andExpect(jsonPath("$.data.schoolId").value(school))
                .andExpect(jsonPath("$.data.repairCost").value(nullValue()));
        mvc.perform(json(as(patch(BASE + "/incidents/" + incident), STAFF), "{\"repairCost\":500000}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(as(patch(BASE + "/incidents/" + incident), MANAGER), "{\"repairCost\":500000}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.repairCost").value(500_000));
        mvc.perform(as(get(BASE + "/incidents/" + incident), MANAGER)).andExpect(jsonPath("$.data.repairCost").value(500_000));
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(jsonPath("$.data.schools[0].figures.repairCost").value(500_000))
                .andExpect(jsonPath("$.data.total.repairCost").value(500_000));

        // Lost: off the books and off the school's count from today, still remembered at the school.
        setStatus(lost, "lost", 200);
        mvc.perform(as(get(BASE + "/assets/" + lost), MANAGER)).andExpect(jsonPath("$.data.status").value("lost"))
                .andExpect(jsonPath("$.data.disposedOn").value(notNullValue())).andExpect(jsonPath("$.data.schoolId").value(school));
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(jsonPath("$.data.total.assetCount").value(2))
                .andExpect(jsonPath("$.data.disposed.assetCount").value(1)).andExpect(jsonPath("$.data.disposed.cost").value(36_000_000))
                .andExpect(jsonPath("$.data.schools[0].figures.cost").value(36_000_000))
                .andExpect(jsonPath("$.data.years[0].cost").value(108_000_000));
        mvc.perform(as(get(BASE + "/schools/" + school), MANAGER)).andExpect(jsonPath("$.data.assetCount").value(1));
        mvc.perform(as(get(BASE + "/dashboard"), MANAGER)).andExpect(jsonPath("$.data.cost").value(72_000_000));

        // Found again: back where it was booked.
        setStatus(lost, "deployed", 200);
        mvc.perform(as(get(BASE + "/assets/" + lost), MANAGER)).andExpect(jsonPath("$.data.disposedOn").value(nullValue()));
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(jsonPath("$.data.total.assetCount").value(3));

        // A sale contract takes the machine off the books too.
        String sale = contract("sale", "active", 0);
        move("transfer", List.of(ids.get(1)), ",\"schoolId\":\"%s\"".formatted(school), 409);
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(1)), STAFF), "{\"ownership\":\"sold\",\"contractId\":\"" + sale + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.disposedOn").value(notNullValue()));
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(jsonPath("$.data.total.assetCount").value(2))
                .andExpect(jsonPath("$.data.disposed.assetCount").value(1));
    }

    /** A transfer to the school the machine already stands at is refused. */
    private void move(String kind, List<String> ids, String extra, int expected) throws Exception {
        String payload = "{\"kind\":\"%s\",\"assetIds\":[\"%s\"]%s}".formatted(kind, String.join("\",\"", ids), extra);
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), payload)).andExpect(status().is(expected));
    }

    @Test
    void statusByHandNeverMovesAMachineAndMoneyDatesNeedFinance() throws Exception {
        List<String> ids = stock("S-1", "PC", 3, 12_000_000);
        String placed = ids.get(0);
        move("handover", List.of(placed), ",\"schoolId\":\"%s\",\"roomId\":\"%s\"".formatted(school, room));

        // At a school: not back to stock by hand, and never deployed or lent by hand from stock.
        mvc.perform(json(as(patch(BASE + "/assets/" + placed), STAFF), "{\"status\":\"in_stock\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_USE_MOVEMENT"));
        setStatus(ids.get(1), "deployed", 409);
        setStatus(ids.get(1), "lent", 409);
        setStatus(placed, "in_repair", 200);
        setStatus(placed, "deployed", 200);

        // Retired leaves the school and frees the contract; it may come back to stock, not to "in repair".
        setStatus(placed, "retired", 200);
        mvc.perform(as(get(BASE + "/assets/" + placed), STAFF)).andExpect(jsonPath("$.data.schoolId").value(nullValue()))
                .andExpect(jsonPath("$.data.roomId").value(nullValue())).andExpect(jsonPath("$.data.disposedOn").value(notNullValue()));
        setStatus(placed, "in_repair", 409);
        setStatus(placed, "in_stock", 200);
        // Retiring wins over a holder sent in the same request.
        mvc.perform(json(as(patch(BASE + "/assets/" + placed), STAFF), "{\"status\":\"retired\",\"ownerUserName\":\"Cô Lan\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerUserName").value(nullValue()));
        setStatus(placed, "in_stock", 200);
        mvc.perform(as(get(BASE + "/assets/" + placed), STAFF)).andExpect(jsonPath("$.data.disposedOn").value(nullValue()));

        // Recall clears the contract's ownership; a second open movement and status changes are blocked meanwhile.
        String partnership = contract("partnership", "active", 0);
        move("handover", List.of(ids.get(1)), ",\"schoolId\":\"%s\",\"contractId\":\"%s\"".formatted(school, partnership));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.ownership").value("partnership"));
        String recall = draft("recall", List.of(ids.get(1)), "");
        setStatus(ids.get(1), "lost", 409);
        mvc.perform(as(delete(BASE + "/assets/" + ids.get(1)), MANAGER)).andExpect(status().isConflict());
        mvc.perform(json(as(post(BASE + "/movements/" + recall + "/status"), STAFF), "{\"status\":\"cancelled\"}"))
                .andExpect(status().isOk());
        move("recall", List.of(ids.get(1)), "");
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"))
                .andExpect(jsonPath("$.data.ownership").value("unassigned")).andExpect(jsonPath("$.data.contractId").value(nullValue()));

        // Nothing is handed over under an ended contract, but its machines can still be taken back.
        move("handover", List.of(ids.get(2)), ",\"schoolId\":\"%s\",\"contractId\":\"%s\"".formatted(school, partnership));
        mvc.perform(json(as(patch(BASE + "/contracts/" + partnership), STAFF), "{\"status\":\"ended\"}")).andExpect(status().isOk());
        move("recall", List.of(ids.get(2)), ",\"schoolId\":\"%s\",\"contractId\":\"%s\"".formatted(school, partnership));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(2)), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"))
                .andExpect(jsonPath("$.data.contractId").value(nullValue()));
        mvc.perform(json(as(post(BASE + "/movements"), STAFF), "{\"kind\":\"handover\",\"assetIds\":[\"%s\"],\"schoolId\":\"%s\",\"contractId\":\"%s\"}"
                .formatted(ids.get(1), school, partnership))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_CONTRACT_ENDED"));

        // The dates that drive depreciation are money on a costed machine.
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(2)), STAFF), "{\"purchaseDate\":\"2020-01-01\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(2)), MANAGER), "{\"purchaseDate\":\"2026-02-01\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void depreciationStopsAfterTheDisposalMonthAndClosedHistoryBlocksDeletion() throws Exception {
        List<String> ids = stock("D-1", "PC", 2, 36_000_000);
        sql("update ams_assets set status = 'lost', disposed_on = date '2026-06-15' where id = ?", ids.get(0));

        mvc.perform(as(get(BASE + "/depreciation/2026-06"), MANAGER)).andExpect(jsonPath("$.data.rows", hasSize(2)))
                .andExpect(jsonPath("$.data.summary.thisMonth").value(2_000_000));
        mvc.perform(as(get(BASE + "/depreciation/2026-07"), MANAGER)).andExpect(jsonPath("$.data.rows", hasSize(1)))
                .andExpect(jsonPath("$.data.summary.thisMonth").value(1_000_000))
                .andExpect(jsonPath("$.data.summary.totalCost").value(36_000_000));
        // What was left when it went: three months charged (April to June).
        mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), MANAGER)).andExpect(jsonPath("$.data.bookValue").value(33_000_000));

        mvc.perform(as(post(BASE + "/depreciation/2026-07/close"), MANAGER)).andExpect(status().isOk());
        mvc.perform(as(delete(BASE + "/assets/" + ids.get(1)), MANAGER)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_ASSET_IN_CLOSED_PERIOD"));
        mvc.perform(as(delete(BASE + "/assets/" + ids.get(0)), MANAGER)).andExpect(status().isNoContent());
    }

    @Test
    void aMachineStaysInRepairWhileAnotherIncidentIsStillBeingWorkedOn() throws Exception {
        String asset = stock("R-1", "PC", 1, 1000).get(0);
        String first = JsonPath.read(mvc.perform(json(as(post(BASE + "/incidents"), STAFF),
                "{\"assetId\":\"%s\",\"title\":\"Hỏng nguồn\"}".formatted(asset))).andReturn().getResponse().getContentAsString(), "$.data.id");
        String second = JsonPath.read(mvc.perform(json(as(post(BASE + "/incidents"), STAFF),
                "{\"assetId\":\"%s\",\"title\":\"Hỏng ổ cứng\"}".formatted(asset))).andReturn().getResponse().getContentAsString(), "$.data.id");
        for (String id : List.of(first, second)) {
            mvc.perform(json(as(patch(BASE + "/incidents/" + id), STAFF), "{\"status\":\"in_progress\"}")).andExpect(status().isOk());
        }
        mvc.perform(json(as(patch(BASE + "/incidents/" + first), STAFF), "{\"status\":\"resolved\"}")).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/assets/" + asset), STAFF)).andExpect(jsonPath("$.data.status").value("in_repair"));
        mvc.perform(json(as(patch(BASE + "/incidents/" + second), MANAGER), "{\"status\":\"resolved\",\"repairCost\":-1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/incidents/" + second), STAFF), "{\"status\":\"resolved\"}")).andExpect(status().isOk());
        mvc.perform(as(get(BASE + "/assets/" + asset), STAFF)).andExpect(jsonPath("$.data.status").value("in_stock"));
    }

    @Test
    void newKindsOfEquipmentAreAddedByAdminsAndNameTheirAssets() throws Exception {
        categoryId("PC");
        String printer = "{\"code\":\"in\",\"name\":\"Máy in\",\"depreciationMonths\":60}";
        mvc.perform(json(as(post(BASE + "/categories"), MANAGER), printer)).andExpect(status().isForbidden());
        String id = JsonPath.read(mvc.perform(json(as(post(BASE + "/categories"), ADMIN), printer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("IN")).andExpect(jsonPath("$.data.depreciationMonths").value(60))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(json(as(post(BASE + "/categories"), ADMIN), printer)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_CATEGORY_DUPLICATE"));
        mvc.perform(json(as(post(BASE + "/categories"), ADMIN), "{\"code\":\"máy in\",\"name\":\"x\",\"depreciationMonths\":60}"))
                .andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/categories/" + id), ADMIN), "{\"name\":\"Máy in laser\",\"depreciationMonths\":48}"))
                .andExpect(jsonPath("$.data.name").value("Máy in laser")).andExpect(jsonPath("$.data.depreciationMonths").value(48));
        mvc.perform(json(as(patch(BASE + "/categories/" + id), ADMIN), "{\"code\":\"PR\"}")).andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/categories/" + id), ADMIN), "{\"depreciationMonths\":0}")).andExpect(status().isBadRequest());
        mvc.perform(json(as(patch(BASE + "/categories/nope"), ADMIN), "{\"name\":\"x\"}")).andExpect(status().isNotFound());

        String asset = stock("C-1", "IN", 1, 6_000_000).get(0);
        mvc.perform(as(get(BASE + "/assets/" + asset), MANAGER)).andExpect(jsonPath("$.data.code").value(startsWith("ERG-IN-")))
                .andExpect(jsonPath("$.data.depreciationMonths").value(48));
    }

    @Test
    void aFinishedStockCheckListsWhatIsMissingAndWritesItOffAsLost() throws Exception {
        List<String> ids = stock("K-1", "PC", 3, 10_000_000);
        move("handover", ids, ",\"schoolId\":\"%s\",\"roomId\":\"%s\"".formatted(school, room));
        String round = JsonPath.read(mvc.perform(json(as(post(BASE + "/audit-rounds"), STAFF),
                "{\"schoolId\":\"%s\",\"dueDate\":\"2026-12-05\"}".formatted(school))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String code = JsonPath.read(mvc.perform(as(get(BASE + "/assets/" + ids.get(0)), STAFF)).andReturn().getResponse()
                .getContentAsString(), "$.data.code");
        mvc.perform(json(as(post(BASE + "/audit-scans"), STAFF), "{\"roundId\":\"%s\",\"assetCode\":\"%s\"}".formatted(round, code)))
                .andExpect(status().isOk());

        // Two machines not scanned yet; nothing is written off while the round is still open.
        mvc.perform(as(get(BASE + "/audit-rounds/" + round + "/missing"), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2)).andExpect(jsonPath("$.data[0].roomName").value("Phòng máy 1"));
        String lost = "{\"assetIds\":[\"%s\"]}".formatted(ids.get(1));
        mvc.perform(json(as(post(BASE + "/audit-rounds/" + round + "/lost"), STAFF), lost)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("AMS_AUDIT_ROUND_OPEN"));
        mvc.perform(as(post(BASE + "/audit-rounds/" + round + "/finish"), STAFF)).andExpect(jsonPath("$.data.missing").value(2));

        // A machine the round found is not on the list; a missing one leaves the books and the list.
        mvc.perform(json(as(post(BASE + "/audit-rounds/" + round + "/lost"), STAFF), "{\"assetIds\":[\"%s\"]}".formatted(ids.get(0))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errors").value("AMS_AUDIT_NOT_MISSING"));
        mvc.perform(json(as(post(BASE + "/audit-rounds/" + round + "/lost"), STAFF), lost)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.status").value("lost"))
                .andExpect(jsonPath("$.data.disposedOn").value(notNullValue()));
        mvc.perform(as(get(BASE + "/investment"), MANAGER)).andExpect(jsonPath("$.data.total.assetCount").value(2))
                .andExpect(jsonPath("$.data.disposed.assetCount").value(1));
    }

    @Test
    void aHolderOrBorrowerIsAStaffAccountOfTheTenant() throws Exception {
        sql("insert into roles (id, created_at, updated_at, name) values ('r_ams_teacher', now(), now(), 'TEACHER'),"
                + " ('r_ams_student', now(), now(), 'STUDENT')");
        sql("insert into users (id, created_at, updated_at, email, full_name, status, tenant_id, job_title) values"
                + " ('u_lan', now(), now(), 'lan@example.test', 'Nguyễn Thị Lan', 'active', ?, 'Giáo viên Tin học'),"
                + " ('u_hs', now(), now(), 'hs@example.test', 'Nguyễn Văn Học Sinh', 'active', ?, null),"
                + " ('u_other', now(), now(), 'x@example.test', 'Nguyễn Người Ngoài', 'active', 'another-tenant', null)", T, T);
        sql("insert into user_roles (user_id, role_id) values ('u_lan', 'r_ams_teacher'), ('u_hs', 'r_ams_student'),"
                + " ('u_other', 'r_ams_teacher')");

        // Staff only, this tenant only, and no e-mail in the answer.
        mvc.perform(as(get(BASE + "/staff").param("q", "nguyễn"), STAFF)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].id").value("u_lan"))
                .andExpect(jsonPath("$.data[0].jobTitle").value("Giáo viên Tin học")).andExpect(jsonPath("$.data[0].email").doesNotExist());

        List<String> ids = stock("H-1", "PC", 2, 9_000_000);
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(0)), STAFF), "{\"ownerUserId\":\"u_lan\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerUserId").value("u_lan")).andExpect(jsonPath("$.data.ownerUserName").value("Nguyễn Thị Lan"));
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(0)), STAFF), "{\"ownerUserId\":\"u_other\"}")).andExpect(status().isBadRequest());
        // A typed name drops the link to the account.
        mvc.perform(json(as(patch(BASE + "/assets/" + ids.get(0)), STAFF), "{\"ownerUserName\":\"Kho tầng 2\"}"))
                .andExpect(jsonPath("$.data.ownerUserId").value(nullValue())).andExpect(jsonPath("$.data.ownerUserName").value("Kho tầng 2"));

        // A loan to an account puts that person on the machine; taking it back clears both.
        move("lend", List.of(ids.get(1)), ",\"toUserId\":\"u_lan\"");
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.status").value("lent"))
                .andExpect(jsonPath("$.data.ownerUserId").value("u_lan")).andExpect(jsonPath("$.data.ownerUserName").value("Nguyễn Thị Lan"));
        move("recall", List.of(ids.get(1)), "");
        mvc.perform(as(get(BASE + "/assets/" + ids.get(1)), STAFF)).andExpect(jsonPath("$.data.ownerUserId").value(nullValue()))
                .andExpect(jsonPath("$.data.ownerUserName").value(nullValue()));
    }

    @Test
    void aFieldIsEmptiedOnlyWhenTheRequestNamesIt() throws Exception {
        String asset = stock("S-9", "PC", 1, 12_000_000).get(0);
        String path = BASE + "/assets/" + asset;
        mvc.perform(json(as(patch(path), MANAGER),
                "{\"warrantyUntil\":\"2028-01-01\",\"acceptanceDate\":\"2026-02-01\",\"depreciationMonths\":48}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.warrantyUntil").value("2028-01-01"))
                .andExpect(jsonPath("$.data.depreciationMonths").value(48));

        // Leaving a field out keeps it; naming it in "clear" empties it.
        mvc.perform(json(as(patch(path), MANAGER), "{\"note\":\"x\"}"))
                .andExpect(jsonPath("$.data.warrantyUntil").value("2028-01-01"));
        mvc.perform(json(as(patch(path), STAFF), "{\"clear\":[\"warrantyUntil\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.warrantyUntil").value(nullValue()));
        // Dates and months that drive depreciation need the finance right, cleared or changed.
        mvc.perform(json(as(patch(path), STAFF), "{\"clear\":[\"acceptanceDate\"]}")).andExpect(status().isForbidden());
        mvc.perform(json(as(patch(path), MANAGER), "{\"clear\":[\"acceptanceDate\",\"depreciationMonths\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.acceptanceDate").value(nullValue()))
                // The view then answers the months of the category again, not the 48 set by hand.
                .andExpect(jsonPath("$.data.depreciationMonths").value(org.hamcrest.Matchers.not(48)));
        mvc.perform(json(as(patch(path), MANAGER), "{\"clear\":[\"model\"]}")).andExpect(status().isBadRequest());

        String rental = contract("rental", "active", 6_500_000);
        mvc.perform(json(as(patch(BASE + "/contracts/" + rental), MANAGER), "{\"endDate\":\"2026-12-31\"}"))
                .andExpect(jsonPath("$.data.endDate").value("2026-12-31"));
        mvc.perform(json(as(patch(BASE + "/contracts/" + rental), STAFF), "{\"clear\":[\"monthlyFee\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(as(patch(BASE + "/contracts/" + rental), MANAGER), "{\"clear\":[\"endDate\",\"monthlyFee\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.endDate").value(nullValue()))
                .andExpect(jsonPath("$.data.monthlyFee").value(nullValue()));
    }
}
