import org.springframework.boot.gradle.tasks.bundling.BootJar

plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("org.hibernate.orm") version "7.4.18.Final"
	id("org.graalvm.buildtools.native") version "1.1.21"
}

group = "com.watchlog"
version = "0.0.1-SNAPSHOT"
description = "Demo project for Spring Boot"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    developmentOnly("org.springframework.boot:spring-boot-devtools")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.apache.httpcomponents.client5:httpclient5")
	implementation("org.flywaydb:flyway-database-postgresql")
	// Legacy JSON helpers use Jackson 2 directly; keep its version managed by Boot.
	implementation("com.fasterxml.jackson.core:jackson-databind")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	// Google Auth (GA4 service account)
	implementation("com.google.auth:google-auth-library-oauth2-http:1.60.0")
}

hibernate {
	enhancement {
		enableAssociationManagement = true
	}
}

tasks.named<BootJar>("bootJar") {
	// Keep local configuration on the main source set for bootRun and IDE launches.
	exclude("**/application-local.*", "**/.env*")
}

tasks.withType<Test> {
	useJUnitPlatform()
}
