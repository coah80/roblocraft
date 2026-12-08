package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * The focused chat bar of Modules/Chat.lua over a TextBox: modes ([Team], [Name]), slash commands, Enter sends, Escape clears and unfocuses.
 * The text is {@link ChatInput#draft} (it outlives focus) with {@link ChatWindow#cursor}; the window draws the bar, caret and wrapped text.
 */
public final class RobloxChatScreen extends RobloxScreen {
    private int backspaces;
    private final long opened=System.nanoTime();
    private char openingChar;
    private boolean gained;
    private EditBox shadow;
    private CommandSuggestions suggestions;
    private int historyPos=-1;
    private String historyBuffer="";
    private static final double LIST_LINE=24;
    public RobloxChatScreen(char openingChar){this();this.openingChar=openingChar;}
    /** Opens with text already in the bar, as the avatar context menu's Chat does with {@code /w name }: the command is run through the bar's mode switch straight away. */
    public RobloxChatScreen(String initial){this();ChatInput.draft=initial;changed();}
    public RobloxChatScreen(){super("Chat");}
    public boolean isPauseScreen(){return false;}
    /** TextBox:gainFocus: the window fades in over 0.25 s and locks, the caret goes to the end of the draft and starts hidden. */
    @Override protected void init(){
        if(!gained){gained=true;ChatWindow.focusGained();}
        historyPos=minecraft.gui.getChat().getRecentChat().size();
        shadow=new EditBox(font,0,0,width,12,Component.translatable("chat.editBox"));
        shadow.setMaxLength(256);shadow.setBordered(false);shadow.setCanLoseFocus(false);
        addWidget(shadow);setFocused(shadow);
        suggestions=new CommandSuggestions(minecraft,this,shadow,font,false,false,1,10,false,0xD0000000);
        suggestions.setAllowHiding(false);
        sync();
    }
    @Override public void removed(){if(gained){gained=false;ChatWindow.focusLost();}}
    public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);CoreGui.chat(g,true);UiDraw.end(g);
        if(suggestions==null)return;
        sync();
        double k=listScale();
        g.pose().pushPose();g.pose().translate(0,top(),3200);g.pose().scale((float)k,(float)k,1);g.pose().translate(0,-72,0);
        suggestions.render(g,(int)Math.round(mx/k),(int)Math.round(listY(my)));
        g.pose().popPose();
    }
    private double gui(double ui){return ui*UiConfig.scale()/minecraft.getWindow().getGuiScale();}
    private double listScale(){return gui(LIST_LINE)/12;}
    private double top(){return gui(ChatWindow.barBottom())+1;}
    private double listY(double my){return (my-top())/listScale()+72;}
    private void sync(){
        if(shadow==null)return;
        double k=listScale();
        int left=(int)Math.round(gui(ChatWindow.textLeft())/k);
        shadow.setX(left);shadow.setWidth(Math.max(80,(int)Math.round(gui(ChatWindow.textRight())/k)-left));
        boolean edited=!shadow.getValue().equals(ChatInput.draft);
        if(edited)shadow.setValue(ChatInput.draft);
        int at=Math.clamp(ChatWindow.cursor,0,ChatInput.draft.length());
        if(edited||shadow.getCursorPosition()!=at){shadow.setCursorPosition(at);shadow.setHighlightPos(at);suggestions.updateCommandInfo();}
    }
    private void pull(){ChatInput.draft=shadow.getValue();ChatWindow.cursor=shadow.getCursorPosition();String before=ChatInput.draft;changed();if(!before.equals(ChatInput.draft))sync();}
    private void moveInHistory(int step){
        var recent=minecraft.gui.getChat().getRecentChat();
        int next=Math.clamp(historyPos+step,0,recent.size());
        if(next==historyPos)return;
        if(historyPos==recent.size())historyBuffer=ChatInput.draft;
        ChatInput.draft=next==recent.size()?historyBuffer:recent.get(next);
        historyPos=next;
        ChatWindow.cursor=ChatInput.draft.length();
        sync();
        suggestions.setAllowSuggestions(next==recent.size());
    }
    private void jumpWord(int dir){
        String d=ChatInput.draft;int i=Math.clamp(ChatWindow.cursor,0,d.length());
        if(dir<0){while(i>0&&space(d.charAt(i-1)))i--;while(i>0&&!space(d.charAt(i-1)))i--;}
        else{while(i<d.length()&&!space(d.charAt(i)))i++;while(i<d.length()&&space(d.charAt(i)))i++;}
        ChatWindow.cursor=i;
    }
    /** OnChatBarTextChanged: a command followed by whitespace switches the mode and is eaten, then the line is cut to 140 characters. */
    private void changed(){String text=ChatInput.process(ChatInput.draft,false).text();if(text.length()>140)text=text.substring(0,140);ChatInput.draft=text;ChatWindow.cursor=Math.clamp(ChatWindow.cursor,0,text.length());if(suggestions!=null){suggestions.setAllowSuggestions(true);sync();}}
    private void insert(String text){String d=ChatInput.draft;int at=Math.clamp(ChatWindow.cursor,0,d.length());ChatInput.draft=d.substring(0,at)+text+d.substring(at);ChatWindow.cursor=at+text.length();changed();}
    /** Typesetter::isStringSupported: only {@code '!'..'~'} and space reach the box. */
    public boolean charTyped(char c,int mods){if(c==openingChar&&System.nanoTime()-opened<100_000_000L){openingChar=0;return true;}if(c>=0x20&&c<=0x7E)insert(String.valueOf(c));return true;}
    private static boolean space(char c){return c==' '||c=='\t'||c=='\n';}
    /** TextBox.cpp TYPE_BACKSPACE with Ctrl: skip whitespace back from the character at the cursor, then the word, and erase from there to the cursor. */
    private void deleteWord(){
        String d=ChatInput.draft;int cursor=Math.clamp(ChatWindow.cursor,0,d.length()),i=Math.min(d.length()-1,cursor);
        while(i>=0&&space(d.charAt(i)))i--;
        while(i>=0&&!space(d.charAt(i)))i--;
        if(i<0){ChatInput.draft=d.substring(cursor);ChatWindow.cursor=0;}
        else if(i!=cursor){ChatInput.draft=d.substring(0,i)+d.substring(cursor);ChatWindow.cursor=i;}
    }
    public boolean keyPressed(int key,int scan,int mods){
        boolean again=ChatWindow.repeat;
        if(suggestions!=null){sync();if(suggestions.keyPressed(key,scan,mods)){pull();return true;}}
        if(key==GLFW.GLFW_KEY_BACKSPACE&&ChatInput.draft.isEmpty()){if(!again){if(backspaces==0)backspaces=1;else ChatInput.setMode(ChatInput.Mode.ALL,ChatInput.target);}}else if(!again)backspaces=0;
        if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN||key==GLFW.GLFW_KEY_HOME||key==GLFW.GLFW_KEY_END){if(!again)ChatWindow.pagingKey(key);return true;}
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){String line=ChatInput.draft.strip();if(!line.isEmpty())minecraft.gui.getChat().addRecentChat(line);ChatInput.draft=ChatInput.submit(ChatInput.draft);ChatWindow.cursor=ChatInput.draft.length();onClose();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){ChatInput.draft="";ChatWindow.cursor=0;onClose();return true;}
        String d=ChatInput.draft;int cursor=Math.clamp(ChatWindow.cursor,0,d.length());
        boolean ctrl=(mods&GLFW.GLFW_MOD_CONTROL)!=0;
        switch(key){
            case GLFW.GLFW_KEY_LEFT->{if(ctrl)jumpWord(-1);else ChatWindow.cursor=Math.max(0,cursor-1);sync();}
            case GLFW.GLFW_KEY_RIGHT->{if(ctrl)jumpWord(1);else ChatWindow.cursor=Math.min(d.length(),cursor+1);sync();}
            case GLFW.GLFW_KEY_UP->moveInHistory(-1);
            case GLFW.GLFW_KEY_DOWN->moveInHistory(1);
            case GLFW.GLFW_KEY_DELETE->{if(cursor<d.length()){int end=cursor+1;if(ctrl){end=cursor;while(end<d.length()&&!space(d.charAt(end)))end++;while(end<d.length()&&space(d.charAt(end)))end++;}ChatInput.draft=d.substring(0,cursor)+d.substring(end);changed();}}
            case GLFW.GLFW_KEY_BACKSPACE->{
                if(ctrl)deleteWord();else if(cursor>0){ChatInput.draft=d.substring(0,cursor-1)+d.substring(cursor);ChatWindow.cursor=cursor-1;}
                changed();}
            default->{if(pasteChord(key,mods))insert(clipboard());}
        }
        return true;}
    /** The wheel over the history frame scrolls it (ScrollingFrame wheel rules); elsewhere it does nothing while the box has focus. */
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){if(suggestions!=null&&suggestions.mouseScrolled(dy))return true;ChatWindow.wheelAt(px(mx),py(my),dy);return true;}
    /** TextBox.preProcessMouseEvent: a left press inside the box moves the caret to the end and restarts the blink; one anywhere else releases focus and is not sunk, so it is replayed to the HUD. */
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(suggestions!=null&&suggestions.mouseClicked(mx/listScale(),listY(my),button)){pull();return true;}
        if(button!=0)return true;
        if(ChatWindow.inTextBox(px(mx),py(my))){ChatWindow.restartBlink();return true;}
        onClose();CoreGui.click(minecraft.mouseHandler.xpos(),minecraft.mouseHandler.ypos(),button);return true;
    }
}
