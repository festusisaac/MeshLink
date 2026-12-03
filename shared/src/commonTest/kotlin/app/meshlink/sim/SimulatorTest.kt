@file:OptIn(ExperimentalCoroutinesApi::class)

package app.meshlink.sim

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SimulatorTest {

    private fun TestScope.simulator(range: Float, speed: Float = 1f) = Simulator(
        parentScope = backgroundScope,
        config = SimulatorConfig(initialRange = range, initialSpeed = speed),
        random = Random(SEED),
        clock = { testScheduler.currentTime },
    )

    private fun TestScope.runTicks(simulator: Simulator, count: Int) {
        repeat(count) {
            simulator.tick()
            runCurrent()
        }
    }

    @Test
    fun alertReachesAllNodesWhenEveryoneIsInRange() = runTest {
        val simulator = simulator(range = 5_000f)
        runTicks(simulator, 1)

        simulator.sendAlertFromRandomNode()
        runCurrent()
        runTicks(simulator, 5)

        val stats = assertNotNull(simulator.state.value.stats)
        assertEquals(50, stats.reached)
        assertEquals(1.0, stats.averageHops)
    }

    @Test
    fun alertStaysAtOriginWithZeroRange() = runTest {
        val simulator = simulator(range = 0f)
        runTicks(simulator, 1)

        simulator.sendAlertFromRandomNode()
        runCurrent()
        runTicks(simulator, 20)

        val state = simulator.state.value
        assertEquals(1, assertNotNull(state.stats).reached)
        assertTrue(state.links.isEmpty())
        assertEquals(1, state.nodes.count { it.isOrigin })
    }

    @Test
    fun alertSpreadsOverMultipleHopsWithModerateRange() = runTest {
        val simulator = simulator(range = 250f, speed = 2f)
        runTicks(simulator, 1)

        simulator.sendAlertFromRandomNode()
        runCurrent()
        runTicks(simulator, 300)

        val stats = assertNotNull(simulator.state.value.stats)
        assertEquals(50, stats.reached)
        assertTrue(assertNotNull(stats.averageHops) > 1.0)
    }

    @Test
    fun resetClearsTheAlert() = runTest {
        val simulator = simulator(range = 5_000f)
        runTicks(simulator, 1)
        simulator.sendAlertFromRandomNode()
        runCurrent()

        simulator.reset()
        runTicks(simulator, 1)

        assertEquals(null, simulator.state.value.stats)
        assertTrue(simulator.state.value.nodes.none { it.hasAlert })
    }

    private companion object {
        const val SEED = 42
    }
}
