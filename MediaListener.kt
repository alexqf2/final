package com.kiaplay

import android.service.notification.NotificationListenerService

/** Servicio vacío a propósito: solo sirve para que Android nos deje leer las
 *  sesiones de música activas (MediaSessionManager). El usuario lo activa una vez
 *  en Ajustes > Acceso a notificaciones. */
class MediaListener : NotificationListenerService()
