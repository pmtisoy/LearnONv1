package com.learnon.learner;

import org.junit.Test;
import static org.junit.Assert.*;

public class DeadlinePolicyTest {
    @Test public void offlineTimeUsesElapsedTimeRatherThanUserClock(){assertEquals(100_050,DeadlinePolicy.trustedNow(100_000,1000,4,5000,1050,4,5050));}
    @Test public void rebootRequiresNewServerTime(){assertEquals(-1,DeadlinePolicy.trustedNow(100_000,1000,4,5000,1050,5,5050));}
    @Test public void clockRollbackCannotReopenQuiz(){assertEquals(-1,DeadlinePolicy.trustedNow(100_000,1000,4,500_000,1050,4,100_000));}
    @Test public void deadlineIsExclusiveAndFinalSubmissionLocksEditing(){
        assertTrue(DeadlinePolicy.canEdit(999,1000,false));assertFalse(DeadlinePolicy.canEdit(1000,1000,false));
        assertFalse(DeadlinePolicy.canEdit(1001,1000,false));assertFalse(DeadlinePolicy.canEdit(999,1000,true));assertFalse(DeadlinePolicy.canEdit(-1,1000,false));
    }
}
