package com.smartattendance.mobile.features.attendance;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService.Guidance;
import com.smartattendance.mobile.databinding.ScreenCheckInBinding;

// Build with assembleDebugAndroidTest -PcheckInUiTest and run with:
// am instrument -w com.smartattendance.mobile.scantest.test/com.smartattendance.mobile.features.attendance.CheckInUiTest
// No account, camera or check-in submission required.
public final class CheckInUiTest extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }


    @Override public void onStart() {
        Bundle result = new Bundle();
        com.smartattendance.mobile.core.evidence.FacePoolingSmoke.verify(getTargetContext());
        verifyOfflineReceipt();
        verifyCheckoutQueue();
        var retry = new FaceRetry();
        for (int attempt = 1; attempt <= 4; attempt++) {
            int message = attempt < 3 ? R.string.ci_face_retry : R.string.ci_face_correction;
            require(getTargetContext().getString(message).equals(retry.message(getTargetContext())));
        }
        Intent intent = new Intent(getTargetContext(), FaceVerificationActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(FaceVerificationActivity.EXTRA_MODE, FaceVerificationActivity.MODE_CHECK_IN);
        Activity activity = startActivitySync(intent);
        waitForIdleSync();
        runOnMainSync(() -> {
            View root = activity.findViewById(android.R.id.content);
            var ui = ScreenCheckInBinding.bind(((android.view.ViewGroup) root).getChildAt(0));
            require(activity.getString(R.string.ci_no_shift).contentEquals(ui.instruction.getText()));
            require(ui.preview.getPreviewStreamState().getValue()
                    != androidx.camera.view.PreviewView.StreamState.STREAMING);
            require(ui.camera.getHeight() > 0 && ui.action.isShown());
            var guidance = new CheckInGuidance(ui);
            guidance.render(2, "← Quay nhẹ sang trái", false, false, Guidance.STANDARD, 0);
            require("Quay nhẹ sang trái".contentEquals(ui.instruction.getText()));
            require("2/4".contentEquals(ui.step.getText()));
            guidance.render(3, "Quay nhẹ sang phải →", false, false, Guidance.STANDARD, 0);
            require("Quay nhẹ sang phải".contentEquals(ui.instruction.getText()));
            guidance.render(4, "", false, false, Guidance.HOLD_EYES, 68);
            require(ui.eyes.getProgress() == 68 && ui.eyes.isShown());
            guidance.render(4, "Hãy mở cả hai mắt", true, false, Guidance.OPEN_EYES, 0);
            require(ui.eyes.getProgress() == 0);
            guidance.render(0, "Phát hiện nhiều khuôn mặt", true, false, Guidance.RESTART, 0);
            require(!ui.eyes.isShown() && ui.step.length() == 0);
            ui.back.performClick();
            require(activity.isFinishing());
        });
        waitForIdleSync();
        var session = new com.smartattendance.mobile.core.security.SecureSessionManager(getTargetContext());
        var current = CheckOutSession.current(session);
        if (current.matches(current)) {
            throw new AssertionError("Use an isolated emulator without an active shift");
        }
        Activity checkout = startActivitySync(new Intent(intent)
                .putExtra(FaceVerificationActivity.EXTRA_MODE, FaceVerificationActivity.MODE_CHECK_OUT));
        waitForIdleSync();
        runOnMainSync(() -> {
            View root = checkout.findViewById(android.R.id.content);
            var ui = ScreenCheckInBinding.bind(((android.view.ViewGroup) root).getChildAt(0));
            require(checkout.getString(R.string.co_title).contentEquals(ui.title.getText()));
            require(checkout.getString(R.string.co_time).contentEquals(ui.label.getText()));
            require(checkout.getString(R.string.co_session).contentEquals(ui.instruction.getText()));
            require(ui.preview.getPreviewStreamState().getValue()
                    != androidx.camera.view.PreviewView.StreamState.STREAMING);
            require(checkout.findViewById(R.id.btnConfirmVerify) == null);
            ui.action.performClick();
            require(checkout.isFinishing());
        });
        for (var mode : new AttendanceScanMode[]{AttendanceScanMode.TEMP_OUT, AttendanceScanMode.TEMP_IN}) {
            waitForIdleSync();
            Activity other = startActivitySync(new Intent(intent)
                    .putExtra(FaceVerificationActivity.EXTRA_MODE, mode.name()));
            waitForIdleSync();
            runOnMainSync(() -> {
                var ui = ScreenCheckInBinding.bind(((android.view.ViewGroup)
                        other.findViewById(android.R.id.content)).getChildAt(0));
                boolean out = mode == AttendanceScanMode.TEMP_OUT;
                require(other.getString(out ? R.string.temp_out_title : R.string.temp_in_title)
                        .contentEquals(ui.title.getText()));
                require(other.getString(out ? R.string.temp_reason : R.string.temp_session)
                        .contentEquals(out ? ui.hint.getText() : ui.instruction.getText()));
                require(ui.factors.isShown() == !out);
                require(other.findViewById(R.id.btnConfirmVerify) == null);
                require(ui.preview.getPreviewStreamState().getValue()
                        != androidx.camera.view.PreviewView.StreamState.STREAMING);
                other.finish();
            });
        }
        Activity enrollment = startActivitySync(new Intent(getTargetContext(), FaceEnrollmentActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        runOnMainSync(() -> {
            var ui = ScreenCheckInBinding.bind(((android.view.ViewGroup)
                    enrollment.findViewById(android.R.id.content)).getChildAt(0));
            require(enrollment.getString(R.string.face_pa4_title).contentEquals(ui.title.getText()));
            require(ui.enrollmentMessage.isShown());
            require(!ui.factors.isShown() && !ui.camera.isShown());
            require(ui.preview.getPreviewStreamState().getValue()
                    != androidx.camera.view.PreviewView.StreamState.STREAMING);
            enrollment.finish();
        });
        result.putString("stream", "PASS: enrollment PA4 without camera for signed-out users, shared scan UI, TEMP_OUT reason, TEMP_IN session, factors, "
                + "offline ordering, deduplication, SFace 4 frames, retry, eye progress, exit");
        finish(Activity.RESULT_OK, result);
    }

    private void verifyCheckoutQueue() {
        var db = androidx.room.Room.inMemoryDatabaseBuilder(getTargetContext(),
                com.smartattendance.mobile.core.local.SmartAttendanceDb.class).build();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        String owner = java.util.UUID.randomUUID().toString();
        var queue = new CheckoutQueue(getTargetContext(), db);
        try {
            var gate = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> insert = () -> {
                gate.await();
                return enqueueTestCheckout(queue, owner, "local", null);
            };
            var a = pool.submit(insert);
            var b = pool.submit(insert);
            gate.countDown();
            require(a.get(10, java.util.concurrent.TimeUnit.SECONDS)
                    != b.get(10, java.util.concurrent.TimeUnit.SECONDS));
            require(db.dao().getAllRecordsDesc().size() == 1);
            var row = db.dao().getPendingEventsFifo().get(0);
            row.status = "SYNCING";
            db.dao().updatePendingEvent(row);
            require(!enqueueTestCheckout(queue, owner, "local", "upgraded"));
            require(!queue.pending(java.util.UUID.randomUUID().toString(), "upgraded", "local"));
            row.status = "FAILED";
            db.dao().updatePendingEvent(row);
            require(enqueueTestCheckout(queue, owner, "local", "upgraded"));
            require(!enqueueTestCheckout(queue, owner, null, "upgraded"));
            require(enqueueTestCheckout(queue, owner, null, "restored"));
            require(!enqueueTestCheckout(queue, owner, null, "restored"));
            for (var item : db.dao().getPendingEventsFifo()) {
                item.status = "PENDING_REVIEW";
                db.dao().updatePendingEvent(item);
            }
            require(db.dao().checkoutsSentForReview().size() == 2);
            require(!queue.pending(owner, null, "local"));
            require(enqueueTemporary(queue, owner, "TEMP_OUT"));
            require(!enqueueTemporary(queue, owner, "TEMP_OUT"));
            require(enqueueTemporary(queue, owner, "TEMP_IN"));
            require(!enqueueTemporary(queue, owner, "TEMP_IN"));
            require("TEMP_IN".equals(queue.latest(owner, null, "local", false)));
            require(queue.latest(owner, null, "other", false) == null);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        } finally {
            pool.shutdownNow();
            db.close();
        }
    }

    private boolean enqueueTemporary(CheckoutQueue queue, String owner, String action) throws Exception {
        String id = java.util.UUID.randomUUID().toString();
        String time = "TEMP_OUT".equals(action) ? "2026-12-17T08:01:00Z" : "2026-12-17T08:02:00Z";
        var record = new com.smartattendance.mobile.core.local.AttendanceRecordEntity(
                id, "local", "active", action, time, "", "", true, true, true);
        String payload = owner + "|" + com.smartattendance.mobile.core.security.QueueCipher.seal(
                getTargetContext(), id, "{}");
        var event = new com.smartattendance.mobile.core.local.PendingEventEntity(
                id, "local", action, payload, time, "PENDING", 0);
        return queue.saveTemporary(owner, null, record, event, () -> "PRESENT");
    }

    private boolean enqueueTestCheckout(CheckoutQueue queue, String owner,
            String client, String server) throws Exception {
        String id = java.util.UUID.randomUUID().toString();
        String time = "2026-12-17T08:00:00Z";
        String json = new com.google.gson.Gson().toJson(
                new com.smartattendance.mobile.core.network.Slice2Api.SessionActionRequest(
                        id, server, client, time, null));
        String payload = owner + "|" + com.smartattendance.mobile.core.security.QueueCipher.seal(
                getTargetContext(), id, json);
        var record = new com.smartattendance.mobile.core.local.AttendanceRecordEntity(
                id, client, "active", "CHECK_OUT", time, "", "", true, true, true);
        var event = new com.smartattendance.mobile.core.local.PendingEventEntity(
                id, client, "CHECK_OUT", payload, time, "PENDING", 0);
        return queue.saveOnce(owner, server, record, event, () -> true);
    }

    private void verifyOfflineReceipt() {
        var db = androidx.room.Room.inMemoryDatabaseBuilder(getTargetContext(),
                com.smartattendance.mobile.core.local.SmartAttendanceDb.class).build();
        try {
            var dao = db.dao();
            String timestamp = "2026-12-17T07:00:00Z";
            var record = new com.smartattendance.mobile.core.local.AttendanceRecordEntity(
                    "event", "client", "shift", "CHECK_IN", timestamp, "", "", true, true, true);
            var event = new com.smartattendance.mobile.core.local.PendingEventEntity(
                    "event", "client", "CHECK_IN", "", timestamp, "PENDING", 0);
            var changes = dao.observeQueueChanges();
            var counts = new java.util.concurrent.LinkedBlockingQueue<Integer>();
            androidx.lifecycle.Observer<Integer> observer = counts::add;
            runOnMainSync(() -> changes.observeForever(observer));
            try {
                expectCount(counts, 0);
                dao.saveAttendanceEvent(record, event);
                expectCount(counts, 1);
                require(dao.getAllRecordsDesc().size() == 1);
                event.status = "FAILED";
                event.payloadJson = com.smartattendance.mobile.core.sync.OfflineSyncPolicy.FACE_MISMATCH;
                dao.updatePendingEvent(event);
                expectCount(counts, 0);
                require(dao.failedCheckIn("client") == 1 && dao.failedCheckIn("other") == 0);
                require(dao.getPendingEventsFifo().isEmpty());
            } finally {
                runOnMainSync(() -> changes.removeObserver(observer));
            }
        } finally {
            db.close();
        }
    }

    private void expectCount(java.util.concurrent.BlockingQueue<Integer> counts, int expected) {
        try {
            require(Integer.valueOf(expected).equals(counts.poll(5, java.util.concurrent.TimeUnit.SECONDS)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("Check-in UI regression");
    }
}
