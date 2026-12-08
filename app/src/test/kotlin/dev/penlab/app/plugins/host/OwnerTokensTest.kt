package dev.penlab.app.plugins.host

import android.os.Binder
import android.os.IBinder
import java.lang.reflect.Proxy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerTokensTest {
  @Test
  fun aBinderInPenLabsOwnProcessIsRefused() {
    // Its linkToDeath does nothing: a capture or chip tied to it would never end.
    assertFalse(OwnerTokens.isRemote(Binder()))
  }

  @Test
  fun aProxyForAnotherProcessIsAccepted() {
    // Stands in for android.os.BinderProxy (not a Binder subclass), which is what another app's token arrives as.
    val proxy = Proxy.newProxyInstance(IBinder::class.java.classLoader, arrayOf(IBinder::class.java)) { _, _, _ -> null } as IBinder
    assertTrue(OwnerTokens.isRemote(proxy))
  }
}
