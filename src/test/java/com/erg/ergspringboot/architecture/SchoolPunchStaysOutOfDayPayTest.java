package com.erg.ergspringboot.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/** erg-system#584: the extra punch at the school never reaches day pay, so only these classes may see its data. */
class SchoolPunchStaysOutOfDayPayTest {

    @Test
    void onlyTheSchoolPunchCodeReadsItsTables() {
        noClasses()
                .that().resideOutsideOfPackages("..timekeeping.persistence..", "..timekeeping.internal.school..")
                .and().haveSimpleNameNotStartingWith("SchoolAssignmentService")
                // the service's read half: admin views of assignments, nothing of pay
                .and().haveSimpleNameNotStartingWith("SchoolAssignmentViews")
                .and().haveSimpleNameNotStartingWith("SiteShiftConfigService")
                .should().dependOnClassesThat().haveSimpleNameStartingWith("TkSchool")
                .check(new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("com.erg.ergspringboot"));
    }
}
