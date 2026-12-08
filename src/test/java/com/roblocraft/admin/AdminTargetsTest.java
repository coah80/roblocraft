package com.roblocraft.admin;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

public class AdminTargetsTest {
    private final AdminTargets.Target me=new AdminTargets.Target(UUID.randomUUID(),"Sam","Coah",3);
    private final AdminTargets.Target other=new AdminTargets.Target(UUID.randomUUID(),"Alice","Builder",2);
    private final AdminTargets.Target owner=new AdminTargets.Target(UUID.randomUUID(),"Alfred","Owner",4);
    private final List<AdminTargets.Target> players=List.of(me,other,owner);
    private List<AdminTargets.Target> parse(String text) { return AdminTargets.parse(text,me,players,new Random(1337)); }
    @Test void emptyAndMeTargetSelf() { assertEquals(List.of(me),parse(""));assertEquals(List.of(me),parse("ME")); }
    @Test void allAndOthers() { assertEquals(players,parse("all"));assertEquals(List.of(other,owner),parse("others")); }
    @Test void randomReturnsOneOnlinePlayer() { var chosen=parse("random");assertEquals(1,chosen.size());assertTrue(players.contains(chosen.getFirst())); }
    @Test void commaPrefixesAndDisplayNamesIgnoreCaseAndDeduplicate() { assertEquals(List.of(me,other,owner),parse("me,AL,Builder,me"));assertEquals(List.of(me),parse("coa"));assertTrue(parse("nobody").isEmpty()); }
    @Test void permissionsRequireCommandLevelAndTargetRank() {
        assertTrue(AdminTargets.allowed("fly",other,other));assertFalse(AdminTargets.allowed("btools",other,other));
        for(String command:List.of("btools","btools2")){assertTrue(AdminTargets.allowed(command,me,other));assertFalse(AdminTargets.allowed(command,other,other));}assertFalse(AdminTargets.allowed("fly",me,owner));assertTrue(AdminTargets.allowed("unfly",owner,me));
        var nonop=new AdminTargets.Target(UUID.randomUUID(),"NoOp","NoOp",0);assertFalse(AdminTargets.allowed("fly",nonop,nonop));
    }
}
