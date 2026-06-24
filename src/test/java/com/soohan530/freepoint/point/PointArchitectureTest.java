package com.soohan530.freepoint.point;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class PointArchitectureTest {

	private static JavaClasses classes;

	@BeforeAll
	static void importClasses() {
		classes = new ClassFileImporter()
			.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
			.importPackages("com.soohan530.freepoint.point");
	}

	@Test
	@DisplayName("domain은 api·application·infrastructure에 의존하지 않는다")
	void domainShouldNotDependOnOtherLayers() {
		ArchRule rule = noClasses()
			.that().resideInAPackage("..domain..")
			.should().dependOnClassesThat().resideInAnyPackage(
				"..api..",
				"..application..",
				"..infrastructure.."
			);
		rule.check(classes);
	}

	@Test
	@DisplayName("application은 api에 의존하지 않는다")
	void applicationShouldNotDependOnApi() {
		ArchRule rule = noClasses()
			.that().resideInAPackage("..application..")
			.should().dependOnClassesThat().resideInAPackage("..api..");
		rule.check(classes);
	}

	@Test
	@DisplayName("infrastructure는 api에 의존하지 않는다")
	void infrastructureShouldNotDependOnApi() {
		ArchRule rule = noClasses()
			.that().resideInAPackage("..infrastructure..")
			.should().dependOnClassesThat().resideInAPackage("..api..");
		rule.check(classes);
	}
}
