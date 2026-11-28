plugins {
    `kotlin-dsl`
}

dependencies {
    // Coloca o plugin do Spring Boot no classpath dos plugins de convenção.
    implementation(libs.spring.boot.gradle.plugin)
    implementation(libs.errorprone.gradle.plugin)
}
