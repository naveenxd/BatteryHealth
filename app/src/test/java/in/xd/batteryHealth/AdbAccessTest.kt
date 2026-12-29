package `in`.xd.batteryHealth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbAccessTest {
    @Test
    fun grantCommandsIncludeRequiredPermissionsForTargetPackage() {
        val cmds = AdbAccess.grantCommands("in.xd.batteryHealth")
        assertEquals(5, cmds.size)
        assertTrue(cmds.any { it.contains("android.permission.DUMP") })
        assertTrue(cmds.any { it.contains("android.permission.BATTERY_STATS") })
        assertTrue(cmds.any { it.contains("android.permission.INTERACT_ACROSS_USERS") })
        assertTrue(cmds.any { it.contains("android.permission.PACKAGE_USAGE_STATS") })
        assertTrue(cmds.any { it.contains("GET_USAGE_STATS") && it.contains("allow") })
    }

    @Test
    fun validateCheckinAcceptsValidPayloadAndRejectsDenials() {
        val ok = AdbAccess.validateCheckin("9,0,i,uid,1000,android\n9,1000,l,pwi,uid,12.5")
        assertTrue(ok.isSuccess)

        val empty = AdbAccess.validateCheckin("   \n ")
        assertTrue(empty.isFailure)

        val dumpDenied = AdbAccess.validateCheckin("Permission Denial: requires android.permission.DUMP")
        assertTrue(dumpDenied.isFailure)
        assertEquals("Missing DUMP permission", dumpDenied.exceptionOrNull()?.message)

        val statsDenied = AdbAccess.validateCheckin("Security exception: requires BATTERY_STATS")
        assertTrue(statsDenied.isFailure)
        assertEquals("Missing BATTERY_STATS permission", statsDenied.exceptionOrNull()?.message)

        val genericDenied = AdbAccess.validateCheckin("Operation not allowed")
        assertTrue(genericDenied.isFailure)
        assertEquals(AdbAccess.DEFAULT_DENIAL, genericDenied.exceptionOrNull()?.message)
    }
}
