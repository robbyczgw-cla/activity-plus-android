package xyz.activityplus.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.activityplus.android.core.SystemUnpacker.Area

class SystemUnpackerTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("dumpsys/$name")!!.readText()

    @Test fun emulatorFixtureIsRecognizedAndQuiet() {
        val r = SystemUnpacker.unpack(fixture("batterystats-c.txt"))
        assertTrue(r.recognized)
        assertTrue(r.gmsUidFound)
        assertEquals(834L, r.onBatteryMs)
        assertEquals(0L, r.totalMs)
        assertTrue(r.areas.isEmpty())
        assertTrue(r.isQuiet)
        assertTrue(SystemUnpacker.significantAreas(r).isEmpty())
    }

    @Test fun classifiesAllKnownAreas() {
        // LOCATION
        for (tag in listOf(
            "NlpCollectorWakeLock", "GCoreFlp", "LocationManagerService",
            "GeofencePendingIntentWakeLock", "FusedLocationProvider", "GnssLocationProvider",
            "GpsLocation", "ContextManagerWakeLock", "activity_recognition",
            "ActivityRecognition", "UlrDispatchingService",
        )) {
            assertEquals("Expected LOCATION for $tag", Area.LOCATION, SystemUnpacker.classify(tag))
        }
        // SYNC
        for (tag in listOf(
            "SyncLoopWakeLock", "*sync*/com.google.android.gms.people/com.google/user",
            "PhotosSync", "DriveSync", "ContactsProvider", "CalendarSync",
            "AccountManagerService", "Checkin Service",
        )) {
            assertEquals("Expected SYNC for $tag", Area.SYNC, SystemUnpacker.classify(tag))
        }
        // NEARBY
        for (tag in listOf(
            "NearbyConnections", "FastPairScanner", "WearableService",
            "BluetoothAdapter", "BleScanWakeLock", "CastDeviceController",
            "QuickShareService", "CrossDeviceSync", "UwbRanging",
        )) {
            assertEquals("Expected NEARBY for $tag", Area.NEARBY, SystemUnpacker.classify(tag))
        }
        // MESSAGING
        for (tag in listOf(
            "GCM_LIB", "GCM_CONN_ALARM", "FcmMessaging", "c2dm_wake",
            "MessagingService", "PushReceiver", "WakefulIntentService",
        )) {
            assertEquals("Expected MESSAGING for $tag", Area.MESSAGING, SystemUnpacker.classify(tag))
        }
        // BACKUP
        for (tag in listOf(
            "*backup*", "backup_transport", "BackupManagerService",
            "BackgroundDexOptService", "bg-dexopt", "RestoreSession",
            "OtaDexopt", "SystemUpdateService", "AppUpdate",
        )) {
            assertEquals("Expected BACKUP for $tag", Area.BACKUP, SystemUnpacker.classify(tag))
        }
        // TELEPHONY
        for (tag in listOf(
            "*telephony-radio*", "RILJ", "qcril", "RadioInterface",
            "ImsService", "ModemStats", "CellularData", "PhoneInterfaceManager",
        )) {
            assertEquals("Expected TELEPHONY for $tag", Area.TELEPHONY, SystemUnpacker.classify(tag))
        }
        // AUDIO_MEDIA
        for (tag in listOf("AudioMix", "MediaScannerService", "SoundTriggerMiddleware")) {
            assertEquals("Expected AUDIO_MEDIA for $tag", Area.AUDIO_MEDIA, SystemUnpacker.classify(tag))
        }
        // OTHER and false-positive guards
        for (tag in listOf(
            "*alarm*", "*launch*", "PowerManagerService.WakeLocks",
            "BroadcastQueue", "TotalCount", "DriverWakeLock",
            "NetworkTimeUpdateService", "time_detector", "PhoneWindowManager.mPowerKeyWakeLock", "",
        )) {
            assertEquals("Expected OTHER for $tag", Area.OTHER, SystemUnpacker.classify(tag))
        }
    }

    /** Tags and times as a real Android 12 phone reported them after 16 hours on battery. */
    @Test fun realPhoneIsExplainedInsteadOfLandingInOther() {
        val system = listOf(
            "deviceidle_maint" to 200_729, "AnyMotionDetector" to 30_161,
            "*job*/com.abupdate.fota_demo_iot/com.abupdate.iot_libs.service.JobSchedulerService" to 11_360,
            "NetworkStats" to 1_957, "*alarm*" to 1_187, "deviceidle_going_idle" to 558,
            "*job*/android/com.android.server.pm.DynamicCodeLoggingService" to 438, "NetworkTimeUpdateService" to 147,
        )
        val gms = listOf(
            "GCM_CONN_ALARM" to 14_701,
            "*gms_scheduler*/com.google.android.gms/.potokens.service.IntegrityTokenRefreshTaskService" to 2_879,
            "*gms_scheduler*/com.google.android.gms/.clearcut.uploader.QosUploaderService" to 1_730,
            "*gms_scheduler*/com.google.android.gms/.phenotype.service.sync.PhenotypeConfigurator" to 1_091,
            "*gms_scheduler*/com.google.android.gms/.tapandpay.gcmtask.TapAndPayGcmTaskService" to 117,
            "*gms_scheduler*/com.google.android.gms/.auth.account.be.accountstate.GcmTaskService" to 55,
        )
        fun line(uid: Int, tag: String, ms: Int) = "9,$uid,l,wl,$tag,0,f,0,0,0,0,$ms,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0"
        val r = SystemUnpacker.unpack(
            (listOf("9,0,i,uid,10083,com.google.android.gms") + system.map { line(1000, it.first, it.second) } + gms.map { line(10083, it.first, it.second) })
                .joinToString("\n")
        )
        val by = r.areas.associateBy { it.area }
        assertEquals(Area.DOZE, r.areas.first().area)
        assertEquals(231_448L, by.getValue(Area.DOZE).wakelockMs)
        assertEquals("deviceidle_maint", by.getValue(Area.DOZE).topTags.first().name)
        assertEquals(listOf("com.abupdate.fota_demo_iot"), by.getValue(Area.APP_JOBS).packages)
        assertEquals("JobSchedulerService", by.getValue(Area.APP_JOBS).topTags.single().name)
        assertEquals("a payment task named after Google's scheduler is no push message", 14_701L, by.getValue(Area.MESSAGING).wakelockMs)
        assertEquals(2_879L, by.getValue(Area.SECURITY).wakelockMs)
        assertEquals(1_957L + 1_730L + 1_091L, by.getValue(Area.DIAGNOSTICS).wakelockMs)
        assertEquals(55L, by.getValue(Area.SYNC).wakelockMs)
        assertTrue("less than 2 % unexplained", by.getValue(Area.OTHER).wakelockMs < r.totalMs / 50)
        // Crumbs do not get a row of their own.
        assertEquals(listOf(Area.DOZE, Area.MESSAGING, Area.APP_JOBS), SystemUnpacker.significantAreas(r).map { it.area })
    }

    @Test fun accountNamesNeverLeaveTheReport() {
        val r = SystemUnpacker.unpack("""
            9,0,i,uid,10144,com.google.android.gms
            9,10144,l,wl,*sync*/com.android.contacts/com.google/jane@example.com,0,f,0,0,0,0,90000,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,Mail jane@example.com,0,f,0,0,0,0,30000,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent())
        assertEquals("*sync*/com.android.contacts/com.google", r.areas.first { it.area == Area.SYNC }.topRawTag)
        assertFalse(r.toString().contains("jane"))
    }

    @Test fun aggregatesGmsAndSystemIgnoringOtherApps() {
        val report = """
            9,0,i,vers,36,215,BUILD,BUILD
            9,0,i,uid,1000,android
            9,0,i,uid,10144,com.google.android.gms
            9,0,i,uid,10201,com.example.noisy
            9,0,l,bt,1,3600000,1800000,3600000,1800000,0,0,0,10,3000000,3000000,0
            9,10144,l,wl,NlpCollectorWakeLock,0,f,0,0,0,0,300000,p,12,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,10144,l,wl,GCoreFlp,0,f,0,0,0,0,120000,p,5,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,GnssLocationProvider,0,f,0,0,0,0,60000,p,2,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,10144,l,wl,*sync*/com.google.android.gms.people,0,f,0,0,0,0,180000,p,4,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,*telephony-radio*,0,f,0,0,0,0,0,p,0,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,CustomVendorTag,0,f,0,0,0,0,90000,p,3,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,SmallerMysteryTag,0,f,0,0,0,0,30000,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,10201,l,wl,NlpCollectorWakeLock,0,f,0,0,0,0,999999,p,50,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent()

        val r = SystemUnpacker.unpack(report)
        assertTrue(r.recognized)
        assertTrue(r.gmsUidFound)
        assertEquals(3_600_000L, r.onBatteryMs)
        assertEquals(780_000L, r.totalMs)
        assertEquals(600_000L, r.gmsMs)
        assertEquals(180_000L, r.systemMs)
        assertFalse(r.isQuiet)

        // Sorted descending: LOCATION (480s), SYNC (180s), OTHER (120s); zero-ms TELEPHONY filtered out.
        assertEquals(listOf(Area.LOCATION, Area.SYNC, Area.OTHER), r.areas.map { it.area })

        val loc = r.areas[0]
        assertEquals(480_000L, loc.wakelockMs)
        assertEquals(420_000L, loc.fromGmsMs)
        assertEquals(60_000L, loc.fromSystemMs)
        assertEquals(3, loc.tagCount)
        assertEquals(19L, loc.acquireCount)
        assertEquals("NlpCollectorWakeLock", loc.topRawTag)
        assertEquals(300_000L, loc.topRawTagMs)

        val other = r.areas[2]
        assertEquals(120_000L, other.wakelockMs)
        assertEquals(2, other.tagCount)
        assertEquals("CustomVendorTag", other.topRawTag)
        assertEquals(90_000L, other.topRawTagMs)
    }

    @Test fun handlesCommasQuotesAndEmbeddedMarkersInTagName() {
        val report = """
            9,0,i,uid,10144,com.google.android.gms
            9,10144,l,wl,"Nlp,99,p,f,tail",0,f,0,0,0,0,150000,p,7,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,1000,l,wl,"Mystery,with,commas",0,f,0,0,0,0,80000,p,2,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent()

        val r = SystemUnpacker.unpack(report)
        assertEquals(230_000L, r.totalMs)
        val loc = r.areas.first { it.area == Area.LOCATION }
        assertEquals(150_000L, loc.wakelockMs)
        assertEquals(7L, loc.acquireCount)
        assertEquals("Nlp,99,p,f,tail", loc.topRawTag)

        val other = r.areas.first { it.area == Area.OTHER }
        assertEquals(80_000L, other.wakelockMs)
        assertEquals("Mystery,with,commas", other.topRawTag)
    }

    @Test fun quietThresholdDistinguishesSmallCrumbs() {
        val small = """
            9,0,i,uid,10144,com.google.android.gms
            9,10144,l,wl,NlpWakeLock,0,f,0,0,0,0,59999,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent()
        val rSmall = SystemUnpacker.unpack(small)
        assertTrue(rSmall.isQuiet)
        assertTrue(SystemUnpacker.significantAreas(rSmall).isEmpty())
        assertEquals(1, rSmall.areas.size)

        val atThreshold = """
            9,0,i,uid,10144,com.google.android.gms
            9,10144,l,wl,NlpWakeLock,0,f,0,0,0,0,60000,p,1,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent()
        val rOk = SystemUnpacker.unpack(atThreshold)
        assertFalse(rOk.isQuiet)
        assertEquals(1, SystemUnpacker.significantAreas(rOk).size)
    }

    @Test fun emptyOrPermissionDeniedIsUnrecognized() {
        for (input in listOf("", "Permission Denial: can't dump batterystats from pid=1, uid=10001")) {
            val r = SystemUnpacker.unpack(input)
            assertFalse(r.recognized)
            assertTrue(r.areas.isEmpty())
            assertEquals(0L, r.totalMs)
            assertNull(r.onBatteryMs)
        }
    }

    @Test fun handlesWakelocksBeforeUidTableAndDevicesWithoutGms() {
        val reversed = """
            9,10188,l,wl,GCM_LIB,0,f,0,0,0,0,120000,p,6,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
            9,0,i,uid,10188,com.google.android.gms
        """.trimIndent()
        val rRev = SystemUnpacker.unpack(reversed)
        assertTrue(rRev.gmsUidFound)
        assertEquals(120_000L, rRev.gmsMs)
        assertEquals(Area.MESSAGING, rRev.areas.single().area)

        val noGms = """
            9,0,i,vers,36,215,AOSP,AOSP
            9,0,i,uid,1000,android
            9,1000,l,wl,AudioMix,0,f,0,0,0,0,90000,p,2,0,0,0,0,bp,0,0,0,0,0,w,0,0,0,0
        """.trimIndent()
        val rNoGms = SystemUnpacker.unpack(noGms)
        assertTrue(rNoGms.recognized)
        assertFalse(rNoGms.gmsUidFound)
        assertEquals(0L, rNoGms.gmsMs)
        assertEquals(90_000L, rNoGms.systemMs)
        assertEquals(Area.AUDIO_MEDIA, rNoGms.areas.single().area)
    }
}
