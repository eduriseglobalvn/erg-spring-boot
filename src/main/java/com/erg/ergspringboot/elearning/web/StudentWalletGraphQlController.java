package com.erg.ergspringboot.elearning.web;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.WalletEventResponse;
import com.erg.ergspringboot.elearning.StudentTierOperations;
import com.erg.ergspringboot.elearning.authorization.ElearningDashboardRead;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** The student's own wallet: balance, history and the PET shop's wearables and food. */
@Controller
public class StudentWalletGraphQlController {

    private final StudentTierOperations tiers;
    private final GraphQlAccessSupport accessSupport;

    public StudentWalletGraphQlController(StudentTierOperations tiers, GraphQlAccessSupport accessSupport) {
        this.tiers = tiers;
        this.accessSupport = accessSupport;
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myWallet")
    @ElearningDashboardRead
    public StudentWalletResponse myWallet(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myWallet(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @SchemaMapping(typeName = "ElearningQuery", field = "myWalletHistory")
    @ElearningDashboardRead
    public List<WalletEventResponse> myWalletHistory(@Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.myWalletHistory(accessSupport.verifiedTenantId(principal, tenantId), principal.userId());
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentWalletResponse buyPetItem(@Argument String item, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.buyPetItem(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), item);
    }

    @MutationMapping
    @ElearningDashboardRead
    public StudentWalletResponse wearPetItems(@Argument List<String> items, @Argument String tenantId) {
        ErgPrincipal principal = requirePrincipal("elearning.dashboard.read");
        return tiers.wearPetItems(accessSupport.verifiedTenantId(principal, tenantId), principal.userId(), items);
    }

    private ErgPrincipal requirePrincipal(String permission) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, permission, "*");
        return principal;
    }
}
