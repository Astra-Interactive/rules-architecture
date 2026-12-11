@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class UtilPurityTest {

    @Test
    fun GIVEN_suspend_util_functions_WHEN_checked_THEN_reports_each_with_the_io_text(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteExt.kt",
                """
                suspend fun loadVotes(): List<Int> = emptyList()

                suspend fun String.fetchVote(): Int = 0

                fun String.toVote(): Int = 0
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        val violations = UtilPurity().check(sources)

        assertEquals(
            listOf(
                "String.fetchVote",
                "loadVotes"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move loadVotes out of util: util does no I/O: a member of its owner or a contract " +
                "(arch-package.md, util row).",
            violations.first { violation -> violation.subject == "loadVotes" }.message
        )
    }

    @Test
    fun GIVEN_top_level_var_in_util_WHEN_checked_THEN_reports_it_as_state(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteExt.kt",
                """
                var lastVote: Int = 0

                private var cachedTitle: String? = null

                lateinit var title: String
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        val violations = UtilPurity().check(sources)

        assertEquals(
            listOf(
                "cachedTitle",
                "lastVote",
                "title"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move lastVote out of util: util keeps no state: a member of its owner or a contract " +
                "(arch-package.md, util row).",
            violations.first { violation -> violation.subject == "lastVote" }.message
        )
    }

    @Test
    fun GIVEN_top_level_val_holding_mutable_state_WHEN_checked_THEN_reports_each_by_type_or_initializer(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteState.kt",
                """
                val votes = MutableStateFlow(0)

                val events = MutableSharedFlow<Int>()

                val items = mutableListOf<Int>()

                val index = mutableMapOf<String, Int>()

                val seen = mutableSetOf<String>()

                val open = mutableStateOf(false)

                val lock = Mutex()

                val counter = AtomicInteger(0)

                val owner = AtomicReference<String>()

                val total = java.util.concurrent.atomic.AtomicLong()

                val typed: MutableList<Int> = ArrayList()

                private val flag: AtomicBoolean = AtomicBoolean()
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        val violations = UtilPurity().check(sources)

        assertEquals(
            listOf(
                "counter",
                "events",
                "flag",
                "index",
                "items",
                "lock",
                "open",
                "owner",
                "seen",
                "total",
                "typed",
                "votes"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move votes out of util: util keeps no state: a member of its owner or a contract " +
                "(arch-package.md, util row).",
            violations.first { violation -> violation.subject == "votes" }.message
        )
    }

    @Test
    fun GIVEN_atomic_and_accumulator_state_in_every_form_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteCounters.kt",
                """
                import java.util.concurrent.atomic.AtomicLong as Counter
                import java.util.concurrent.atomic.FutureStriped
                import kotlinx.atomicfu.atomic

                val double = AtomicDouble(0.0)

                val doubleArray = AtomicDoubleArray(2)

                val adder = LongAdder()

                val doubleAdder = DoubleAdder()

                val accumulator = LongAccumulator(Long::plus, 0)

                val doubleAccumulator = DoubleAccumulator(Double::plus, 0.0)

                val declared: LongAdder = LongAdder()

                val integers = AtomicIntegerArray(2)

                val kotlinInt = AtomicInt(0)

                val kotlinReference = AtomicReference<String>("")

                val fuReference = AtomicRef<String>("")

                val fuArray = AtomicBooleanArray(2)

                val aliased = Counter()

                val imported = FutureStriped()

                val builder = atomic(0)

                val qualifiedBuilder = kotlinx.atomicfu.atomic(0)

                val qualifiedKotlin = kotlin.concurrent.AtomicInt(0)

                val qualifiedType: java.util.concurrent.atomic.Unlisted = make()

                val qualifiedFu: kotlinx.atomicfu.Unlisted = make()
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(
            listOf(
                "accumulator",
                "adder",
                "aliased",
                "builder",
                "declared",
                "double",
                "doubleAccumulator",
                "doubleAdder",
                "doubleArray",
                "fuArray",
                "fuReference",
                "imported",
                "integers",
                "kotlinInt",
                "kotlinReference",
                "qualifiedBuilder",
                "qualifiedFu",
                "qualifiedKotlin",
                "qualifiedType"
            ),
            UtilPurity().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_names_that_only_look_atomic_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteRules.kt",
                """
                val rule = AtomicityRule()

                val intensity = AtomicIntensity()

                val declared: AtomicityRule = AtomicityRule.DEFAULT

                val unimported = atomic(1)

                val adderName = "LongAdder"
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilPurity().check(sources))
    }

    @Test
    fun GIVEN_compose_mutable_state_builders_in_util_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteState.kt",
                """
                val list = mutableStateListOf<Int>()

                val map = mutableStateMapOf<String, Int>()

                val int = mutableIntStateOf(0)

                val float = mutableFloatStateOf(0f)

                val long = mutableLongStateOf(0L)

                val double = mutableDoubleStateOf(0.0)

                val snapshot: SnapshotStateList<Int> = mutableStateListOf()

                val intState: MutableIntState = mutableIntStateOf(0)
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(
            listOf(
                "double",
                "float",
                "int",
                "intState",
                "list",
                "long",
                "map",
                "snapshot"
            ),
            UtilPurity().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_state_behind_a_supertype_or_a_scope_function_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteState.kt",
                """
                val view: StateFlow<Int> = MutableStateFlow(0)

                val chained = mutableListOf<Int>().apply { add(1) }

                val tapped = mutableListOf<Int>().also { println(it) }

                val withArrow = mutableMapOf<String, () -> Int>()

                val nested = mutableListOf<Map<String, Int>>()

                val lock = kotlinx.coroutines.sync.Mutex()

                val wrapped: Lock = Mutex()
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(
            listOf(
                "chained",
                "lock",
                "nested",
                "tapped",
                "view",
                "withArrow",
                "wrapped"
            ),
            UtilPurity().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_values_that_only_mention_mutable_state_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteValues.kt",
                """
                val NEW_BUFFER: () -> MutableList<Int> = { mutableListOf() }

                val OPTIONAL_FACTORY: (() -> MutableList<Int>)? = null

                val HANDLER = { mutableListOf<Int>() }

                val RESERVED: Set<String> = mutableSetOf("a").apply { add("b") }.toSet()

                val SNAPSHOT = mutableListOf(1).toList()

                val mode = AtomicMode.STRICT

                val declaredMode: AtomicMode = AtomicMode.LAX

                val lazyBuffer by lazy { mutableListOf<Int>() }

                val size: Int get() = mutableListOf(1).size

                val fresh
                    get() = mutableListOf<Int>()
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilPurity().check(sources))
    }

    @Test
    fun GIVEN_constants_immutable_values_and_conversions_in_util_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.util/VoteExt.kt",
                """
                const val MAX_VOTES = 3

                val DEFAULT_VOTES = listOf(1, 2, 3)

                val VOTE_PATTERN = Regex("vote-(\\d+)")

                val VOTE_TIMEOUT = 5.seconds

                val LABEL = "MutableStateFlow and mutableListOf in text"

                // val ignored = mutableListOf<Int>()
                val lazyVotes by lazy { listOf(1) }

                val String.slug: String
                    get() = lowercase()

                var String.title: String
                    get() = trim()
                    set(value) = Unit

                @Composable
                fun DrawableResource.asPainter(): Painter = TODO()

                fun Listener.asFlow(): Flow<Int> = callbackFlow { awaitClose { } }

                fun String.toVote(): Int = 0
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilPurity().check(sources))
    }

    @Test
    fun GIVEN_suspend_functions_and_state_outside_util_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.usecase/CountVotesUseCase.kt",
                """
                class CountVotesUseCase {
                    private val votes = MutableStateFlow(0)

                    suspend fun count(): Int = votes.value
                }
                """
            )
            .main(
                "x.vote.vote.model/Vote.kt",
                "data class Vote(val id: Int)"
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilPurity().check(sources))
    }
}
