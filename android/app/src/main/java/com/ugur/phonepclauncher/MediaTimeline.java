package com.ugur.phonepclauncher;

// Use elapsed time rather than wall time so a phone clock change cannot seek the track.
final class MediaTimeline {
    private String track;
    private long anchor, sampled, reported, lastGood;
    long duration;
    boolean playing;

    long position(long now) {
        long delta = playing ? Math.max(0, Math.min(now, lastGood + 6000) - sampled) : 0;
        return Math.min(duration, anchor + delta);
    }

    boolean keepDuringGap(long now) {
        return duration > 0 && now - lastGood < 3500;
    }

    void update(String id, long position, long length, boolean running, long now) {
        long predicted = position(now);
        boolean same = length > 0 && id.equals(track) && Math.abs(length - duration) < 1000;
        long next = Math.max(0, Math.min(position, length));
        if (same && next == reported && now - lastGood < 6000) {
            // Some players only publish a new position on seek or pause.
            anchor = predicted;
        } else if (same && running && playing && next > reported && now - lastGood < 6000
                && Math.abs(predicted - next) < 1250) {
            // The Windows snapshot can be up to one poll old. Don't rewind for small jitter.
            anchor = Math.max(predicted, next);
        } else {
            anchor = next;
        }
        reported = next;
        duration = Math.max(0, length);
        anchor = Math.min(duration, anchor);
        playing = running && duration > 0;
        track = id;
        sampled = lastGood = now;
    }
}
