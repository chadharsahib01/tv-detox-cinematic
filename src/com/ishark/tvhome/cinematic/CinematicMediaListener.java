package com.ishark.tvhome.cinematic;

import android.service.notification.NotificationListenerService;

/**
 * User-enabled notification listener required by Android for MediaSessionManager access.
 * It intentionally stores no notifications and performs no background polling.
 */
public final class CinematicMediaListener extends NotificationListenerService {
}
