package com.erg.ergspringboot.ams;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Dependency rules are verified for every module in ModulithVerificationTest; this checks the module boots alone. */
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.STANDALONE)
@ActiveProfiles("test")
// The slice runs no Flyway (FlywayConfig is outside the module); AmsControllerIT covers the schema.
@TestPropertySource(properties = "spring.jpa.properties.jakarta.persistence.schema-generation.database.action=none")
class AmsModuleTest {

    // Collaborators from the users module and from platform (not a module), outside the standalone slice.
    @MockitoBean ErgPolicyService policy;
    @MockitoBean UserRepository users;
    @MockitoBean EducationUnitRepository educationUnits;
    @MockitoBean PrivateObjectStorage storage;

    @Autowired
    private ApplicationContext context;

    @Test
    void moduleBootstrapsWithItsFacade() {
        assertThat(context.getBean(AmsOperations.class)).isNotNull();
    }
}
