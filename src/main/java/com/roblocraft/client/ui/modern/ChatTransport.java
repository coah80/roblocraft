package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import java.util.List;

public interface ChatTransport {
    record Command(String name,String[] aliases,String description){}
    List<CoreGui.Message> history();
    String send(String text);
    List<Command> commands();
    String targetLabel();
    void clearTarget();
    int characterLimit();

    final class Legacy implements ChatTransport {
        private static final List<Command> COMMANDS=List.of(
            new Command("/clear",new String[]{"/cls"},"Clears the chat window"),
            new Command("/console",new String[]{},"Opens the developer console"),
            new Command("/e",new String[]{"/emote"},"Plays an emote"),
            new Command("/help",new String[]{"/?"},"Lists the chat commands"),
            new Command("/mute",new String[]{"/m"},"Mutes a player"),
            new Command("/team",new String[]{"/t"},"Sends to your team"),
            new Command("/unmute",new String[]{"/um"},"Unmutes a player"),
            new Command("/version",new String[]{"/v"},"Shows the chat version"),
            new Command("/whisper",new String[]{"/w"},"Whispers to a player"));
        @Override public List<CoreGui.Message> history(){return ChatWindow.MESSAGES;}
        @Override public List<Command> commands(){return COMMANDS;}
        @Override public int characterLimit(){return 200;}
        @Override public String targetLabel(){return switch(ChatInput.mode){case TEAM->"[Team]";case WHISPER->"[To "+ChatInput.target+"]";default->"";};}
        @Override public void clearTarget(){ChatInput.setMode(ChatInput.Mode.ALL,ChatInput.target);}
        @Override public String send(String text){
            String s=text.strip();
            if(s.equalsIgnoreCase("/clear")||s.equalsIgnoreCase("/cls")){ChatWindow.MESSAGES.clear();return "";}
            if(s.equalsIgnoreCase("/version")||s.equalsIgnoreCase("/v")){CoreGui.system("Roblocraft TextChatService (2026 UI) "+net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("roblocraft").map(c->c.getMetadata().getVersion().getFriendlyString()).orElse(""));return "";}
            String routed=com.roblocraft.luau.client.ClientHost.routeChat(s);
            if(routed!=null)return routed;
            if(s.equalsIgnoreCase("/console")){DeveloperConsole.open();return "";}
            if(s.equalsIgnoreCase("/help")||s.equals("/?")){CoreGui.system("These are the available commands:");for(var c:COMMANDS)CoreGui.system(c.name()+(c.aliases().length>0?" ("+String.join(", ",c.aliases())+")":"")+" - "+c.description());return "";}
            if(s.regionMatches(true,0,"/m ",0,3))s="/mute "+s.substring(3);
            if(s.regionMatches(true,0,"/um ",0,4))s="/unmute "+s.substring(4);
            return ChatInput.submit(s);
        }
    }
}
