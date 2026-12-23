package com.adventurebook;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class DomainDependenciesTest {

    private final JavaClasses production = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("com.adventurebook");

    @Test
    void theGameRulesUseOnlyTheJdk() {
        classes().that().resideInAPackage("com.adventurebook.domain..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage("com.adventurebook.domain..", "java..")
                .check(production);
    }

    /** So that commands can be processed by something other than Kafka. */
    @Test
    void theGamesDoNotKnowKafka() {
        noClasses().that().resideInAPackage("com.adventurebook.game..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.adventurebook.kafka..", "org.apache.kafka..", "org.springframework.kafka..")
                .check(production);
    }
}
