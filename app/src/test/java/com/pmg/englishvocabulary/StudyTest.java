package com.pmg.englishvocabulary;

import org.junit.Test;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Calendar;
import static org.junit.Assert.*;

public class StudyTest {
    @Test public void initialAndDelayedReviews() {
        Fsrs good = Fsrs.review(0,0,0,3);
        assertEquals(2.3065,good.stability,1e-8);
        assertEquals(2.118103970459,good.difficulty,1e-8);
        assertEquals(2*Fsrs.DAY,good.interval(90));
        Fsrs pass = Fsrs.review(good.stability,good.difficulty,3*Fsrs.DAY,3);
        Fsrs fail = Fsrs.review(good.stability,good.difficulty,3*Fsrs.DAY,1);
        assertEquals(13.82690369435,pass.stability,1e-8);
        assertEquals(0.63685069924,fail.stability,1e-8);
        assertTrue(fail.difficulty > pass.difficulty);
        assertTrue(pass.interval(95) < pass.interval(90));
    }

    @Test public void sameDayAndRatingsStayInBounds() {
        for (int grade=1;grade<=4;grade++) {
            Fsrs m=Fsrs.review(0,0,0,grade);
            for (int i=0;i<200;i++) {
                m=Fsrs.review(m.stability,m.difficulty,600000,grade);
                assertTrue(m.stability>=0.001 && m.difficulty>=1 && m.difficulty<=10);
                assertTrue(m.interval(99)>=Fsrs.DAY);
            }
        }
    }

    @Test public void onlyConsecutiveFailuresTriggerRelearning() {
        StudyOptions o = new StudyOptions();
        Fsrs m=Fsrs.review(0,0,0,1);
        int failed=o.failures(0,1);
        assertFalse(o.relearn(failed));
        assertEquals(10*Fsrs.MINUTE,o.delay(m,1,failed));
        for (int grade=2;grade<=4;grade++) assertEquals(0,o.failures(failed,grade));
        failed=o.failures(failed,1);
        assertTrue(o.relearn(failed));
        assertEquals(60*Fsrs.MINUTE,o.delay(m,1,failed));
        o.values[2]=3;
        assertFalse(o.relearn(failed));
    }

    @Test public void localHoursAndOvernightWindows() {
        StudyOptions o=new StudyOptions();
        Calendar c=Calendar.getInstance();
        c.clear();
        c.set(2026,0,15,0,0);
        long day=c.getTimeInMillis(), hour=60*Fsrs.MINUTE;
        assertEquals(day+8*hour,o.permitted(day+7*hour));
        assertEquals(day+8*hour,o.permitted(day+8*hour));
        assertEquals(day+32*hour,o.permitted(day+21*hour));
        o.start=22*60; o.end=6*60;
        assertEquals(day+3*hour,o.permitted(day+3*hour));
        assertEquals(day+22*hour,o.permitted(day+12*hour));
    }

    @Test public void cardsSupportOldAndNewFormats() throws Exception {
        JSONObject lesson=new JSONObject().put("word","ship")
                .put("meanings",new JSONArray().put(new JSONObject().put("pl","statek").put("definition","a large boat")))
                .put("examples",new JSONArray().put(new JSONObject().put("en","A ship.")))
                .put("flashcards",new JSONArray().put(new JSONObject().put("question","ship?").put("answer","statek"))
                        .put(new JSONObject().put("front","statek?").put("back","ship")));
        assertEquals("ship?",Flashcard.from(lesson,0).question);
        assertEquals("ship",Flashcard.from(lesson,1).answer);
        assertEquals("A ____.",Flashcard.from(lesson,2).question);
        lesson.remove("flashcards");
        assertEquals("a large boat",Flashcard.from(lesson,0).answer);
        assertTrue(Flashcard.from(lesson,1).question.contains("a large boat"));
    }
}
