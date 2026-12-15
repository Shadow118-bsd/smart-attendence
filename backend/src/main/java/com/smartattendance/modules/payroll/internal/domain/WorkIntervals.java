package com.smartattendance.modules.payroll.internal.domain;

import java.time.*;
import java.util.*;

public final class WorkIntervals {
    private WorkIntervals() {}
    public record Span(Instant start, Instant end) {
        public Span {
            if (!start.isBefore(end)) throw new IllegalArgumentException();
        }
        public long seconds() { return Duration.between(start,end).getSeconds(); }
        public long millis() { return Duration.between(start,end).toMillis(); }
        public boolean night(ZoneId zone) {
            int hour=start.atZone(zone).getHour();
            return hour>=22 || hour<6;
        }
        public boolean overlaps(Span other) { return start.isBefore(other.end) && other.start.isBefore(end); }
        public Span intersect(Span other) {
            return overlaps(other) ? new Span(start.isAfter(other.start)?start:other.start,end.isBefore(other.end)?end:other.end) : null;
        }
    }
    public static List<Span> union(Collection<Span> input) {
        List<Span> result = new ArrayList<>();
        for (var span : input.stream().sorted(Comparator.comparing(Span::start)).toList()) {
            int i=result.size()-1;
            if (i<0 || result.get(i).end.isBefore(span.start)) result.add(span);
            else if (result.get(i).end.isBefore(span.end)) result.set(i,new Span(result.get(i).start,span.end));
        }
        return result;
    }
    public static List<Span> subtract(Span work, Collection<Span> excluded) {
        var cursor=work.start;
        List<Span> result = new ArrayList<>();
        for (Span span : union(excluded)) {
            Span cut = span.intersect(work);
            if (cut==null) continue;
            if (cursor.isBefore(cut.start)) result.add(new Span(cursor,cut.start));
            cursor=cut.end;
        }
        if (cursor.isBefore(work.end)) result.add(new Span(cursor,work.end));
        return result;
    }
    public static List<Span> split(Span work, ZoneId zone) {
        var cursor=work.start;
        List<Span> result=new ArrayList<>();
        while (cursor.isBefore(work.end)) {
            var time=cursor.atZone(zone);
            var date=time.toLocalDate();
            var boundary=(time.getHour()<6 ? date.atTime(6,0).atZone(zone) :
                    time.getHour()<22 ? date.atTime(22,0).atZone(zone) : date.plusDays(1).atStartOfDay(zone)).toInstant();
            var end=boundary.isBefore(work.end)?boundary:work.end;
            result.add(new Span(cursor,end));
            cursor=end;
        }
        return result;
    }
}
