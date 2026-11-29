package app.morphe.patches.chmate

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.util.findMutableMethodOf
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TRAFFIC_OKHTTP = "Lapp/morphe/extension/chmate/TrafficOkHttp;"
private const val TRAFFIC_NET = "Lapp/morphe/extension/chmate/TrafficNet;"
private const val EXTENSION_PREFIX = "Lapp/morphe/extension/"

/**
 * Detailed traffic measurement hooks (see TrafficDetail in the extension).
 *
 * Two passive instrumentation points, both fail-soft by design: if a shape
 * does not match, that point is skipped and patching continues. Nothing here
 * may ever fail the build or change network behaviour.
 *
 * 1. OkHttp: client classes are matched by shape (a one-argument constructor
 *    taking their builder, at least two List fields, an SSLSocketFactory and
 *    an X509TrustManager field). The client constructor (and build(), when it
 *    survives R8 inlining) gets a call to TrafficOkHttp.install(builder),
 *    which reflectively registers counting interceptors on the builder's
 *    interceptor lists, identified by their generic signatures. This covers
 *    the bundled, obfuscated OkHttp copies used by ChMate itself and by
 *    bundled SDKs.
 * 2. java.net: URL.openConnection()/openStream() call sites outside the
 *    extension package are routed through TrafficNet, which wraps the real
 *    connection with a counting delegate. Extension classes are skipped so
 *    extension fetches keep their existing per-feature counting and nothing
 *    is counted twice. If the HTTPS-transport patch rewrote a call site
 *    first (or rewrites it after), that site is simply measured by one of
 *    the two, never both, because only live Ljava/net/URL; references match.
 */
internal fun BytecodePatchContext.patchTrafficMeasure() {
    var builders = 0
    var connections = 0

    // Pass 1: collect client -> builder type pairs by shape.
    val buildersByClient = mutableMapOf<String, String>()
    boundClassForEach("TrafficMeasurePatch:clients") { classDef ->
        try {
            val listFields = classDef.fields.count { it.type == "Ljava/util/List;" }
            val hasSslFactory = classDef.fields.any { it.type == "Ljavax/net/ssl/SSLSocketFactory;" }
            val hasTrustManager = classDef.fields.any { it.type == "Ljavax/net/ssl/X509TrustManager;" }
            if (listFields < 2 || !hasSslFactory || !hasTrustManager) return@boundClassForEach
            classDef.methods
                .filter { it.name == "<init>" && it.parameterTypes.size == 1 }
                .forEach { ctor ->
                    val builderType = ctor.parameterTypes[0].toString()
                    if (builderType != classDef.type && builderType.startsWith("L")) {
                        buildersByClient[classDef.type] = builderType
                    }
                }
        } catch (ignored: Exception) {
            // Fail-soft: a shape mismatch simply means "not an OkHttp client".
        }
    }

    // Pass 2: hook client construction. R8 usually inlines OkHttp's trivial
    // Builder.build() into its callers, so the reliable point is the client
    // constructor that takes the builder: at its head the builder's lists
    // have not been copied yet, so install() can still register on them.
    // A surviving build() is hooked as well; install() is idempotent per
    // builder instance, so registering through both is harmless.
    if (buildersByClient.isNotEmpty()) {
        val clientByBuilder = buildersByClient.entries.associate { (client, builder) -> builder to client }
        boundClassForEach("TrafficMeasurePatch:constructors") { classDef ->
            try {
                val builderType = buildersByClient[classDef.type]
                if (builderType != null) {
                    classDef.methods
                        .filter { it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(builderType) }
                        .forEach { ctor ->
                            mutableClassDefBy(classDef).findMutableMethodOf(ctor).addInstructions(
                                0,
                                """
                                    invoke-static { p1 }, $TRAFFIC_OKHTTP->install(Ljava/lang/Object;)V
                                """.trimIndent(),
                            )
                            builders++
                        }
                    return@boundClassForEach
                }
                val clientType = clientByBuilder[classDef.type] ?: return@boundClassForEach
                if (classDef.fields.count { it.type == "Ljava/util/List;" } < 2) return@boundClassForEach
                classDef.methods
                    .filter { method ->
                        method.parameterTypes.isEmpty()
                            && method.returnType == clientType
                            && !AccessFlags.STATIC.isSet(method.accessFlags)
                    }
                    .forEach { build ->
                        mutableClassDefBy(classDef).findMutableMethodOf(build).addInstructions(
                            0,
                            """
                                invoke-static { p0 }, $TRAFFIC_OKHTTP->install(Ljava/lang/Object;)V
                            """.trimIndent(),
                        )
                        builders++
                    }
            } catch (ignored: Exception) {
                // Fail-soft per class.
            }
        }
    }

    // Pass 3: java.net call sites outside the extension package.
    boundClassForEach("TrafficMeasurePatch:javanet") { classDef ->
        if (classDef.type.startsWith(EXTENSION_PREFIX)) return@boundClassForEach
        try {
            val mutableClass by lazy { mutableClassDefBy(classDef) }
            classDef.methods.forEach methodLoop@ { method ->
                val instructions = method.implementation?.instructions?.toList() ?: return@methodLoop
                instructions.forEachIndexed { index, instruction ->
                    val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                        ?: return@forEachIndexed
                    if (reference.definingClass != "Ljava/net/URL;") return@forEachIndexed
                    val parameters = reference.parameterTypes.map(CharSequence::toString)
                    val supported = when (reference.name) {
                        "openConnection" -> parameters.isEmpty() || parameters == listOf("Ljava/net/Proxy;")
                        "openStream" -> parameters.isEmpty()
                        else -> false
                    }
                    if (!supported) return@forEachIndexed
                    val (opcode, registers) = when (instruction) {
                        is FiveRegisterInstruction -> {
                            val regs = listOf(
                                instruction.registerC, instruction.registerD,
                                instruction.registerE, instruction.registerF, instruction.registerG,
                            ).take(instruction.registerCount).joinToString(", ") { "v$it" }
                            "invoke-static" to "{ $regs }"
                        }
                        is RegisterRangeInstruction -> "invoke-static/range" to
                            "{ v${instruction.startRegister} .. v${instruction.startRegister + instruction.registerCount - 1} }"
                        else -> return@forEachIndexed
                    }
                    mutableClass.findMutableMethodOf(method).replaceInstruction(
                        index,
                        "$opcode $registers, $TRAFFIC_NET->${reference.name}(Ljava/net/URL;${parameters.joinToString("")})${reference.returnType}",
                    )
                    connections++
                }
            }
        } catch (ignored: Exception) {
            // Fail-soft per class.
        }
    }

    println("Traffic measure: $builders OkHttp builders, $connections java.net calls")
}
