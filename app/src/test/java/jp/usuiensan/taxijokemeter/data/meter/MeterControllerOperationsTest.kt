package jp.usuiensan.taxijokemeter.data.meter

import jp.usuiensan.taxijokemeter.domain.measurement.OccupancyState
import jp.usuiensan.taxijokemeter.domain.meter.MeterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class MeterControllerOperationsTest {
    @Test fun concurrentRuntimeUpdatesPreserveRestAndGpsFields() {
        MeterRuntimeStore.update { MeterRuntimeSnapshot() }
        val barrier = CyclicBarrier(2)
        val firstRestUpdate = AtomicBoolean(true)
        val firstGpsUpdate = AtomicBoolean(true)
        val executor = Executors.newFixedThreadPool(2)

        try {
            val rest = executor.submit {
                MeterRuntimeStore.update { current ->
                    if (firstRestUpdate.getAndSet(false)) barrier.await(5, TimeUnit.SECONDS)
                    current.copy(restIntervalId = "rest-1")
                }
            }
            val gps = executor.submit {
                MeterRuntimeStore.update { current ->
                    if (firstGpsUpdate.getAndSet(false)) barrier.await(5, TimeUnit.SECONDS)
                    current.copy(savedSampleCount = 1)
                }
            }

            rest.get(5, TimeUnit.SECONDS)
            gps.get(5, TimeUnit.SECONDS)

            assertEquals("rest-1", MeterRuntimeStore.snapshot.value.restIntervalId)
            assertEquals(1, MeterRuntimeStore.snapshot.value.savedSampleCount)
        } finally {
            executor.shutdownNow()
            MeterRuntimeStore.update { MeterRuntimeSnapshot() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun tripArtifactWorkDoesNotBlockTheOperationQueue() = runBlocking<Unit> {
        // TOTAL直後に次tripを始めても、住所解決・PNG生成の完了を待たずに
        // operationキュー（計測開始）が進むこと。
        val operationDispatcher = newSingleThreadContext("operation")
        val artifactDispatcher = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val release = CountDownLatch(1)
        try {
            val operationScope = CoroutineScope(operationDispatcher)
            val runner = TripArtifactRunner(CoroutineScope(artifactDispatcher))
            val artifactStarted = CompletableDeferred<Unit>()
            val artifact = runner.schedule("trip-1") {
                artifactStarted.complete(Unit)
                release.await(5, TimeUnit.SECONDS)
            }
            artifactStarted.await()

            val measurementStarted = CompletableDeferred<String>()
            operationScope.launch { measurementStarted.complete("started") }
            assertEquals("started", withTimeout(500) { measurementStarted.await() })

            // 別tripのartifactも前tripの生成完了に待たされない。
            val otherTripArtifact = CompletableDeferred<String>()
            runner.schedule("trip-2") { otherTripArtifact.complete("saved") }
            assertEquals("saved", withTimeout(500) { otherTripArtifact.await() })

            release.countDown()
            artifact.join()
        } finally {
            release.countDown()
            operationDispatcher.close()
            artifactDispatcher.close()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun sameTripArtifactsRunInScheduleOrder() = runBlocking<Unit> {
        // 立替変更時の再生成は、TOTAL時の初回生成が終わってから走ること
        // （旧ファイル削除が新しい生成を消さないため）。
        val artifactDispatcher = newSingleThreadContext("artifact")
        val release = CountDownLatch(1)
        try {
            val runner = TripArtifactRunner(CoroutineScope(artifactDispatcher))
            val order = mutableListOf<String>()
            val firstStarted = CompletableDeferred<Unit>()
            val first = runner.schedule("trip-1") {
                order += "initial-start"
                firstStarted.complete(Unit)
                release.await(5, TimeUnit.SECONDS)
                order += "initial-end"
            }
            firstStarted.await()
            val second = runner.schedule("trip-1") { order += "regenerate" }

            Thread.sleep(100)
            assertEquals(listOf("initial-start"), order)

            release.countDown()
            first.join()
            second.join()
            assertEquals(listOf("initial-start", "initial-end", "regenerate"), order)
        } finally {
            release.countDown()
            artifactDispatcher.close()
        }
    }

    @Test fun startsOneTripOnlyFromTripStartStates() {
        assertTrue(startsNewTrip(MeterState.EMPTY))
        assertTrue(startsNewTrip(MeterState.PICKUP))
        assertTrue(startsNewTrip(MeterState.REST))
        assertTrue(startsNewTrip(MeterState.TOTAL))
        assertFalse(startsNewTrip(MeterState.PAYMENT))
    }

    @Test fun tripStartChargesUseOnlyPositiveConfiguredFees() {
        assertEquals(setOf("PICKUP_FEE", "RESERVATION"), tripStartChargeTypes(MeterState.PICKUP, true, 400, 500))
        assertEquals(emptySet<String>(), tripStartChargeTypes(MeterState.EMPTY, true, 0, 0))
    }

    @Test fun tripStartChargesKeepConfiguredAmountsForFareAggregation() {
        assertEquals(mapOf("PICKUP_FEE" to 100L, "RESERVATION" to 500L), tripStartCharges(MeterState.PICKUP, true, 100, 500))
    }

    @Test fun passengerCountIsClampedToOneThroughNine() {
        assertEquals(1, clampPassengerCount(0))
        assertEquals(9, clampPassengerCount(12))
    }

    @Test fun measurementStateRetainsRestAndDeadhead() {
        assertEquals(OccupancyState.REST, measurementOccupancyState(MeterState.REST))
        assertEquals(OccupancyState.DEADHEAD, measurementOccupancyState(MeterState.DEADHEAD))
        assertEquals(OccupancyState.OCCUPIED, measurementOccupancyState(MeterState.OCCUPIED))
    }

    @Test fun currentLocationGeocodeIsThrottledByTimeOrDistance() {
        assertTrue(shouldRefreshCurrentLocation(null, null, null, 0, 35.0, 139.0))
        assertFalse(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 2_000, 35.0001, 139.0001))
        assertFalse(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 2_000, 35.002, 139.0))
        assertTrue(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 2_000, 35.003, 139.0))
        assertTrue(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 61_001, 35.0, 139.0))
        // 精度が15m以内へ改善したら10秒以上空けて取り直す（号補完のため）。
        assertTrue(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 11_000, 35.0, 139.0, 40.0, 12.0))
        assertFalse(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 5_000, 35.0, 139.0, 40.0, 12.0))
        assertFalse(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 11_000, 35.0, 139.0, 12.0, 10.0))
        assertFalse(shouldRefreshCurrentLocation(1_000, 35.0, 139.0, 11_000, 35.0, 139.0, 40.0, 20.0))
    }
}
