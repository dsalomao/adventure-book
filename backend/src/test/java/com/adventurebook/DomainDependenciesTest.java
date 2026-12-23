package com.adventurebook;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

class DomainDependenciesTest {

    @Test
    void theGameRulesUseOnlyTheJdk() {
        var production = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.adventurebook");

        classes().that().resideInAPackage("com.adventurebook.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("com.adventurebook.domain..", "java..")
                .check(production);
    }
}
