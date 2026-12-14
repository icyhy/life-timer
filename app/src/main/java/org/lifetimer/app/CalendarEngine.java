package org.lifetimer.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Calendar days and elapsed seconds are deliberately separate clocks. */
public final class CalendarEngine {
    private CalendarEngine() {}
    public enum Phase { FUTURE, TODAY, PAST, PENDING, WINDOW }
    public static final class Target {
        public final LocalDate first, last;
        public final Instant instant;
        public final ZoneId zone;
        public final String label;
        public final boolean estimate;
        public Target(LocalDate first, LocalDate last, Instant instant, ZoneId zone, String label, boolean estimate) {
            if (last.isBefore(first)) throw new IllegalArgumentException("结束日期不能早于开始日期");
            this.first = first;
            this.last = last;
            this.instant = instant;
            this.zone = zone;
            this.label = label;
            this.estimate = estimate || !first.equals(last);
        }
        public boolean anniversaryAt(Instant now) {
            LocalDate today = now.atZone(zone).toLocalDate();
            return !estimate && !today.isBefore(first) && MonthDay.from(today).equals(MonthDay.from(first))
                && (instant == null || !now.isBefore(instant));
        }
        public Phase phase(Instant now) {
            LocalDate today = now.atZone(zone).toLocalDate();
            if (instant != null) {
                if (now.isBefore(instant)) return Phase.FUTURE;
            } else {
                if (today.isBefore(first)) return Phase.FUTURE;
                if (!today.isAfter(last)) return estimate ? Phase.WINDOW : Phase.TODAY;
            }
            return estimate ? Phase.PENDING : Phase.PAST;
        }
        public String count(Instant now, String unit) {
            LocalDate today = now.atZone(zone).toLocalDate();
            Phase phase = phase(now);
            if (phase == Phase.PENDING) return "待确认";
            if (phase == Phase.WINDOW) return "预计期间";
            if (phase == Phase.TODAY) return "今天";
            if (!first.equals(last)) return label;
            long days = Math.abs(ChronoUnit.DAYS.between(today, first));
            if (instant != null && (days == 0 || unit.equals("时分秒") || unit.equals("小时") || unit.equals("秒"))) {
                long seconds = Math.abs(instant.getEpochSecond() - now.getEpochSecond());
                if (unit.equals("秒")) return seconds + " 秒";
                if (unit.equals("小时")) return String.format(Locale.ROOT,"%.2f 小时", seconds / 3600.0);
                return String.format(Locale.ROOT,"%02d:%02d:%02d", seconds/3600, seconds/60%60, seconds%60);
            }
            if (unit.equals("周")) return (days / 7) + " 周 " + (days % 7) + " 天";
            if (unit.equals("年月日")) {
                LocalDate a = today.isBefore(first) ? today : first;
                LocalDate b = today.isBefore(first) ? first : today;
                long months = ChronoUnit.MONTHS.between(YearMonth.from(a), YearMonth.from(b));
                if (a.plusMonths(months).isAfter(b)) months--;
                long remainder = ChronoUnit.DAYS.between(a.plusMonths(months), b);
                return (months / 12) + " 年 " + (months % 12) + " 月 " + remainder + " 天";
            }
            return days + " 天";
        }
        public double progress(LocalDate start, Instant now) {
            if (start == null || !first.equals(last) || !start.isBefore(first)) return -1;
            long total = ChronoUnit.DAYS.between(start, first);
            long done = ChronoUnit.DAYS.between(start, now.atZone(zone).toLocalDate());
            return Math.max(0, Math.min(1, (double) done / total));
        }
    }

    static int offsetDays(String value) {
        int shift = Integer.parseInt(value);
        if (shift < -100000 || shift > 100000) throw new IllegalArgumentException("偏移天数超出范围");
        return shift;
    }
    static int ageYears(String value) {
        int age = Integer.parseInt(value);
        if (age<0 || age>200) throw new IllegalArgumentException("年龄应为 0 到 200");
        return age;
    }

    public static Target resolve(String kind, String value, String end, String timeZone,
                                 boolean estimated, LocalDate birth, Target anchor) {
        ZoneId zone = ZoneId.of(timeZone);
        switch (kind) {
            case "时刻": {
                LocalDateTime time = LocalDateTime.parse(value.trim().replace(' ', 'T'));
                List<ZoneOffset> offsets = zone.getRules().getValidOffsets(time);
                if (offsets.isEmpty()) throw new IllegalArgumentException("此时刻因夏令时跳变而不存在");
                if (offsets.size() > 1 && end.isEmpty()) throw new IllegalArgumentException("请选择夏令时重复时刻的第一次或第二次");
                ZoneOffset offset = offsets.get(end.equals("第二次") && offsets.size()==2 ? 1 : 0);
                return new Target(time.toLocalDate(), time.toLocalDate(), time.toInstant(offset), zone,
                    time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))+" "+offset, estimated);
            }
            case "年份": {
                Year y = Year.parse(value);
                return new Target(y.atDay(1), y.atMonth(12).atEndOfMonth(), null, zone, y+" 年", true);
            }
            case "月份": {
                YearMonth m = YearMonth.parse(value);
                return new Target(m.atDay(1), m.atEndOfMonth(), null, zone, m.toString(), true);
            }
            case "区间": {
                LocalDate a = LocalDate.parse(value), b = LocalDate.parse(end);
                return new Target(a,b,null,zone,value+" 至 "+end,true);
            }
            case "年龄": {
                if (birth == null) throw new IllegalArgumentException("请关联有生日的人物");
                int age = ageYears(value);
                LocalDate day = birth.plusYears(age);
                if (end.equals("3 月 1 日") && birth.getDayOfMonth()==29 && day.getDayOfMonth()==28) day=day.plusDays(1);
                return new Target(day,day,null,zone,day.toString(),estimated);
            }
            case "相对": {
                if (anchor == null) throw new IllegalArgumentException("请选择有效的参照事件");
                int shift = offsetDays(value);
                LocalDate a=anchor.first.plusDays(shift), b=anchor.last.plusDays(shift);
                return new Target(a,b,null,anchor.zone,a.equals(b)?a.toString():a+" 至 "+b,estimated || anchor.estimate);
            }
            case "日期": {
                LocalDate d = LocalDate.parse(value);
                return new Target(d,d,null,zone,value,estimated);
            }
            default: throw new IllegalArgumentException("未知的时间类型");
        }
    }

    public static final class Seed {
        public final String key, title, value, kind, category;
        public final boolean estimate;
        Seed(String key, String title, String value, String kind, String category, boolean estimate) {
            this.key=key; this.title=title; this.value=value; this.kind=kind; this.category=category; this.estimate=estimate;
        }
    }
    public static List<Seed> templates(LocalDate birth, boolean child, int retirement, int firstSchoolYear) {
        List<Seed> result = new ArrayList<>();
        if (birth == null) return result;
        result.add(new Seed("birth","出生",birth.toString(),"日期","生命",false));
        if (child) {
            result.add(new Seed("hundred","百日",birth.plusDays(99).toString(),"日期","亲情",false));
            int school=firstSchoolYear>0 ? firstSchoolYear : birth.getYear()+(birth.getMonthValue()<=8?6:7);
            String[] labels={"幼儿园入学","小学入学","初中入学","高中入学","高考","大学毕业"};
            int[] years={-3,0,6,9,12,16};
            for(int i=0;i<labels.length;i++)
                result.add(new Seed("school:"+years[i],labels[i],Integer.toString(school+years[i]),"年份","教育",true));
        }
        for(int age:new int[]{10,18,20,30,40,50,60,70,80,90,100})
            result.add(new Seed("age:"+age,age==18?"18 岁成年":age+" 岁",Integer.toString(age),"年龄","生命",false));
        if (retirement>0) result.add(new Seed("retirement","退休",Integer.toString(retirement),"年龄","事业",true));
        return result;
    }
    public static boolean shouldRefresh(boolean exists, boolean manual, boolean removed) {
        return !exists || (!manual && !removed);
    }
}
