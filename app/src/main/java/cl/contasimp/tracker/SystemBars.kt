package cl.contasimp.tracker

import android.os.Build
import android.view.View
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Deja la vista fuera de la barra de estado, la cámara, los botones de Android y el teclado. */
fun fitSystemBars(window: Window, view: View, lightBackground: Boolean) {
    if(Build.VERSION.SDK_INT>=35) WindowCompat.getInsetsController(window,view).apply { isAppearanceLightStatusBars=lightBackground; isAppearanceLightNavigationBars=lightBackground }
    ViewCompat.setOnApplyWindowInsetsListener(view){ v, insets ->
        val i=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
        v.setPadding(i.left,i.top,i.right,i.bottom)
        WindowInsetsCompat.CONSUMED
    }
}
