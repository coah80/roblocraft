package com.roblocraft.client;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.layout.PatternLayout;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class AvatarSoundProbe extends AbstractAppender {
    private final Set<String> sounds=ConcurrentHashMap.newKeySet();
    private final Logger logger=(Logger)LogManager.getRootLogger();

    AvatarSoundProbe(){
        super("avatar_sound_probe",null,PatternLayout.createDefaultLayout(),false,Property.EMPTY_ARRAY);
        start();logger.addAppender(this);
    }

    @Override public void append(LogEvent event){
        String message=event.getMessage().getFormattedMessage();
        String prefix="[RoblocraftTest] sound=";
        if(message.startsWith(prefix))sounds.add(message.substring(prefix.length()).split(" ",2)[0]);
    }

    void verify(){
        logger.removeAppender(this);stop();
        for(String sound:java.util.List.of("action_jump","action_jump_land","action_falling","action_footsteps_plastic","uuhhh"))
            AutotestResults.check("avatar","sound_event_"+sound,sounds.contains(sound),sounds);
    }
}
