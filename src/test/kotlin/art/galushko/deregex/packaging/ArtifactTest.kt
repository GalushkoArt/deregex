package art.galushko.deregex.packaging

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.jar.JarFile

/** What the published jar contains, needs, and shows to its users. The build passes the paths as system properties. */
class ArtifactTest {
    @Test
    fun jarContainsTheLicense() {
        val packaged = JarFile(property("deregex.jar")).use { jar ->
            jar.getInputStream(jar.getEntry("META-INF/LICENSE")).reader().readText()
        }

        assertThat(packaged).startsWith("MIT License").contains("Permission is hereby granted, free of charge")
    }

    @Test
    fun kotlinStandardLibraryIsTheOnlyRuntimeDependency() {
        assertThat(property("deregex.runtimeClasspath").split(File.pathSeparator).map { path -> File(path).name })
            .containsExactlyInAnyOrder("annotations-13.0.jar", "kotlin-stdlib-2.2.21.jar")
    }

    @Test
    fun signaturesOfPublicMembersHaveNoInternalTypes() {
        val types = (visibleMembers() + syntheticConstructors()).flatMap(::typesInSignature).toSet().map { type -> type.name }

        assertThat(types).contains("java.lang.String", "art.galushko.deregex.RegexOptions").noneMatch { name -> "deregex.internal" in name }
    }

    /** Kotlin compiles internal members to public ones with a `$` in their names, so Java code sees them unless they are synthetic. */
    @Test
    fun publicTypesHaveNoInternalMembers() {
        val names = visibleMembers().filterNot { member -> member is Constructor<*> }.map(Member::getName)

        assertThat(names).contains("compile", "generate", "builder", "DEFAULT").noneMatch { name -> '$' in name }
    }

    /** Everything else is created by a function that checks its arguments. */
    @Test
    fun onlyPlainValuesHavePublicConstructors() {
        val constructed = visibleMembers().filterIsInstance<Constructor<*>>().map { constructor -> constructor.declaringClass.simpleName }

        assertThat(constructed).containsExactlyInAnyOrder("Exact", "ExceedsLimit", "Unknown", "Random")
    }

    private fun visibleMembers(): List<Member> = publicTypes()
        .flatMap { type -> type.declaredMethods.toList<Member>() + type.declaredFields + type.declaredConstructors }
        .filter { member -> Modifier.isPublic(member.modifiers) && !member.isSynthetic }

    /** The class file has a public one for each private constructor that a companion object calls, and `api/deregex.api` lists it. */
    private fun syntheticConstructors(): List<Constructor<*>> =
        publicTypes().flatMap { type -> type.declaredConstructors.filter { constructor -> constructor.isSynthetic } }

    private fun typesInSignature(member: Member): List<Class<*>> = when (member) {
        is Field -> listOf(member.type)
        is Constructor<*> -> member.parameterTypes.toList()
        is Method -> member.parameterTypes.toList() + member.returnType
        else -> error("Not a member of a class: $member")
    }

    private fun publicTypes(): List<Class<*>> = JarFile(property("deregex.jar")).use { jar ->
        jar.stream()
            .map { entry -> entry.name }
            .filter { name -> name.matches(Regex("art/galushko/deregex/\\w+(\\$[A-Z]\\w*)?\\.class")) }
            .map { name -> Class.forName(name.removeSuffix(".class").replace('/', '.')) }
            .filter { type -> Modifier.isPublic(type.modifiers) }
            .toList()
    }

    private fun property(name: String): String = checkNotNull(System.getProperty(name)) { "The build does not set $name" }
}
