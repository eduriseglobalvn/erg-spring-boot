package com.erg.ergspringboot.ams.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Each AMS area opens with its own right or with the older wide name, and with nothing else; money follows its own rights. */
class AmsFineRightsIT extends AdminITBase {

    private static final String T = "ams-fine-it";
    private static final String BASE = "/api/v1/ams";
    private static final String MANAGER = "ams.read,ams.manage,ams.delete,ams.finance";

    /** One read route per area. */
    private static final Map<String, String> READS = Map.of(
            "/assets", "ams.asset.read", "/lots", "ams.lot.read", "/movements", "ams.movement.read",
            "/minutes", "ams.movement.read", "/incidents", "ams.incident.read", "/audit-rounds", "ams.inventory.read",
            "/schools", "ams.site.read", "/contracts", "ams.contract.read", "/dashboard", "ams.chart.status");

    /** One write per area: an empty body is refused with 400 or 404 once the door is open, with 403 when it is closed. */
    private static final List<String[]> WRITES = List.of(
            new String[] {"PATCH", "/assets/x", "ams.asset.manage", "ams.manage"},
            new String[] {"DELETE", "/assets/x", "ams.asset.delete", "ams.delete"},
            new String[] {"POST", "/lots", "ams.lot.manage", "ams.manage"},
            new String[] {"POST", "/onboard", "ams.lot.manage", "ams.manage"},
            new String[] {"POST", "/labels/pair", "ams.label.manage", "ams.manage"},
            new String[] {"POST", "/movements", "ams.movement.manage", "ams.manage"},
            new String[] {"POST", "/incidents", "ams.incident.report", "ams.manage"},
            new String[] {"PATCH", "/incidents/x", "ams.incident.resolve", "ams.manage"},
            new String[] {"POST", "/audit-rounds", "ams.inventory.run", "ams.manage"},
            new String[] {"PATCH", "/rooms/x", "ams.site.manage", "ams.manage"},
            new String[] {"DELETE", "/rooms/x", "ams.site.delete", "ams.delete"},
            new String[] {"POST", "/contracts", "ams.contract.manage", "ams.manage"},
            new String[] {"DELETE", "/contracts/x", "ams.contract.delete", "ams.delete"});

    @Autowired MockMvc mvc;

    @BeforeEach
    void seed() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('sch_fine', ?, 'THCS Trần Phú', 'sch_fine', 'school', 'active', now(), now())", T);
    }

    private MockHttpServletResponse call(String method, String path, String permissions, String body) throws Exception {
        var builder = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), BASE + path).header("X-Tenant-ID", T).header("X-User-ID", "fine-user")
                .header("X-Roles", "fine").header("X-Permissions", permissions);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(builder).andReturn().getResponse();
    }

    private int status(String method, String path, String permissions) throws Exception {
        return call(method, path, permissions, method.equals("GET") || method.equals("DELETE") ? null : "{}").getStatus();
    }

    private <V> V read(String path, String permissions, String json) throws Exception {
        return JsonPath.read(call("GET", path, permissions, null).getContentAsString(StandardCharsets.UTF_8), json);
    }

    @Test
    void everyAreaIsReadWithItsOwnRightOrTheOlderName() throws Exception {
        for (var read : READS.entrySet()) {
            assertThat(status("GET", read.getKey(), read.getValue())).as(read.getKey()).isEqualTo(200);
            assertThat(status("GET", read.getKey(), "ams.read")).as(read.getKey()).isEqualTo(200);
            assertThat(status("GET", read.getKey(), "ams.manage")).as(read.getKey()).isEqualTo(200);
            for (String other : READS.values()) {
                if (!other.equals(read.getValue())) {
                    assertThat(status("GET", read.getKey(), other)).as(read.getKey() + " with " + other).isEqualTo(403);
                }
            }
        }
    }

    @Test
    void everyAreaIsChangedWithItsOwnRightOrTheOlderName() throws Exception {
        for (String[] write : WRITES) {
            String route = write[0] + " " + write[1];
            assertThat(status(write[0], write[1], write[2])).as(route + " " + write[2]).isIn(400, 404);
            assertThat(status(write[0], write[1], write[3])).as(route + " " + write[3]).isIn(400, 404);
            assertThat(status(write[0], write[1], "ams.read")).as(route + " ams.read").isEqualTo(403);
            for (String[] other : WRITES) {
                if (!other[2].equals(write[2])) {
                    assertThat(status(write[0], write[1], other[2])).as(route + " with " + other[2]).isEqualTo(403);
                }
            }
        }
    }

    @Test
    void readingPricesChangingThemAndTheTotalAreThreeRights() throws Exception {
        String category = ((List<String>) read("/categories", "ams.read", "$.data[?(@.code=='PC')].id")).get(0);
        String lot = """
                {"supplier":"Minh Phát","invoiceNo":"%s","purchaseDate":"2026-03-20",
                 "lines":[{"categoryId":"%s","model":"HP","quantity":1,"unitCost":12000000,"warrantyMonths":12}]}""";
        assertThat(call("POST", "/lots", "ams.lot.manage,ams.cost.read", lot.formatted("A-1", category)).getStatus()).isEqualTo(403);
        assertThat(call("POST", "/lots", "ams.lot.manage,ams.cost.edit", lot.formatted("A-1", category)).getStatus()).isEqualTo(200);

        assertThat((Object) read("/lots", "ams.lot.read", "$.data[0].totalCost")).isNull();
        assertThat((Object) read("/lots", "ams.lot.read", "$.data[0].lines[0].unitCost")).isNull();
        assertThat((Object) read("/lots", "ams.lot.read,ams.cost.edit", "$.data[0].totalCost")).isNull();
        assertThat((Integer) read("/lots", "ams.lot.read,ams.cost.read", "$.data[0].totalCost")).isEqualTo(12000000);
        assertThat((Object) read("/assets", "ams.asset.read,ams.chart.cost", "$.data.items[0].cost")).isNull();
        assertThat((Integer) read("/assets", "ams.asset.read,ams.cost.read", "$.data.items[0].cost")).isEqualTo(12000000);
        assertThat((Object) read("/dashboard", "ams.chart.status", "$.data.bookValue")).isNull();
        assertThat((Object) read("/dashboard", "ams.chart.status,ams.chart.cost", "$.data.bookValue")).isNotNull();
        assertThat((List<?>) read("/dashboard", "ams.chart.status", "$.data.recentEvents")).isEmpty();
        assertThat((List<?>) read("/dashboard", "ams.read", "$.data.recentEvents")).isNotEmpty();

        String asset = read("/assets", "ams.read", "$.data.items[0].id");
        String price = "{\"cost\":9000000}";
        assertThat(call("PATCH", "/assets/" + asset, "ams.asset.manage,ams.cost.read", price).getStatus()).isEqualTo(403);
        assertThat(call("PATCH", "/assets/" + asset, "ams.asset.manage,ams.cost.edit", price).getStatus()).isEqualTo(200);
        assertThat((Integer) read("/assets/" + asset, MANAGER, "$.data.cost")).isEqualTo(9000000);
    }

    @Test
    void depreciationSheetsAndSettingsFollowTheirOwnRights() throws Exception {
        assertThat(status("GET", "/depreciation/2026-06", "ams.depreciation.read")).isEqualTo(200);
        assertThat(status("GET", "/depreciation/2026-06", "ams.finance")).isEqualTo(200);
        assertThat(status("GET", "/depreciation/2026-06", "ams.cost.read")).isEqualTo(403);
        assertThat(status("POST", "/depreciation/2026-06/close", "ams.depreciation.read")).isEqualTo(403);
        assertThat(status("POST", "/depreciation/2026-06/close", "ams.depreciation.close")).isEqualTo(200);

        String link = "{\"title\":\"Sổ\",\"url\":\"https://docs.google.com/spreadsheets/d/abc\"}";
        assertThat(status("GET", "/sheet-links", "ams.depreciation.export")).isEqualTo(200);
        assertThat(status("GET", "/sheet-links", MANAGER)).as("unchanged for the manager").isEqualTo(403);
        assertThat(call("POST", "/sheet-links", "ams.depreciation.export", link).getStatus()).as("a read right").isEqualTo(403);
        assertThat(call("POST", "/sheet-links", MANAGER, link).getStatus()).as("unchanged for the manager").isEqualTo(403);
        assertThat(call("POST", "/sheet-links", "ams.admin", link).getStatus()).isEqualTo(200);
        assertThat(call("POST", "/sheet-links", "ams.depreciation.export,ams.depreciation.close", link).getStatus()).isEqualTo(200);

        assertThat(status("GET", "/activity-log", "ams.activity.read")).isEqualTo(200);
        assertThat(status("GET", "/role-users", "ams.activity.read")).isEqualTo(403);
        assertThat(status("GET", "/role-users", "ams.settings.manage")).isEqualTo(200);
        assertThat(status("GET", "/activity-log", "ams.settings.manage")).isEqualTo(403);
    }

    @Test
    void theAccountantReadsMoneyAndClosesPeriodsButChangesNoPrice() throws Exception {
        String accountant = permissionsOf(JobRoleCatalog.ACCOUNTANT);
        for (String path : READS.keySet()) assertThat(status("GET", path, accountant)).as(path).isEqualTo(200);
        for (String[] write : WRITES) assertThat(status(write[0], write[1], accountant)).as(write[1]).isEqualTo(403);
        assertThat(status("GET", "/depreciation/2026-06", accountant)).isEqualTo(200);
        assertThat(status("GET", "/sheet-links", accountant)).isEqualTo(200);
        assertThat((Object) read("/dashboard", accountant, "$.data.bookValue")).isNotNull();

        String center = permissionsOf(JobRoleCatalog.CENTER_MANAGER);
        assertThat(status("POST", "/incidents", center)).isEqualTo(400);
        assertThat(status("PATCH", "/incidents/x", center)).isEqualTo(403);
        assertThat(status("GET", "/lots", center)).isEqualTo(403);
        assertThat((Object) read("/dashboard", center, "$.data.bookValue")).isNull();
    }

    private static String permissionsOf(String roleId) {
        return String.join(",", JobRoleCatalog.find(roleId).orElseThrow().role().permissions());
    }
}
