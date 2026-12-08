package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

public final class ModernChatScreen extends RobloxScreen {
    private final long opened=System.nanoTime();
    private char openingChar;
    private boolean gained;
    public ModernChatScreen(char openingChar){super("Chat");this.openingChar=openingChar;}
    public ModernChatScreen(String initial){super("Chat");ChatInput.draft=initial;ModernChat.cursor=initial.length();}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){if(!gained){gained=true;ModernChat.focusGained();}}
    @Override public void removed(){if(gained){gained=false;ModernChat.focusLost();}}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){if(ModernChat.takeHudFocused())return;UiDraw.begin(g);CoreGui.chat(g,true);UiDraw.end(g);}
    private void changed(){String text=ChatInput.draft;if(text.length()>ModernChat.transport.characterLimit())text=text.substring(0,ModernChat.transport.characterLimit());ChatInput.draft=text;ModernChat.cursor=Math.clamp(ModernChat.cursor,0,text.length());ModernChat.updateAuto();}
    private void insert(String text){String d=ChatInput.draft;int at=Math.clamp(ModernChat.cursor,0,d.length());ChatInput.draft=d.substring(0,at)+text+d.substring(at);ModernChat.cursor=at+text.length();changed();}
    @Override public boolean charTyped(char c,int mods){
        if(c==openingChar&&System.nanoTime()-opened<100_000_000L){openingChar=0;return true;}
        if(c>=0x20&&c!=0x7F)insert(String.valueOf(c));return true;
    }
    private static boolean space(char c){return c==' '||c=='\t'||c=='\n';}
    private void jumpWord(int dir){String d=ChatInput.draft;int i=Math.clamp(ModernChat.cursor,0,d.length());
        if(dir<0){while(i>0&&space(d.charAt(i-1)))i--;while(i>0&&!space(d.charAt(i-1)))i--;}else{while(i<d.length()&&!space(d.charAt(i)))i++;while(i<d.length()&&space(d.charAt(i)))i++;}
        ModernChat.cursor=i;}
    private void deleteWord(){String d=ChatInput.draft;int cursor=Math.clamp(ModernChat.cursor,0,d.length()),i=Math.min(d.length()-1,cursor);
        while(i>=0&&space(d.charAt(i)))i--;while(i>=0&&!space(d.charAt(i)))i--;
        if(i<0){ChatInput.draft=d.substring(cursor);ModernChat.cursor=0;}else if(i!=cursor){ChatInput.draft=d.substring(0,i)+d.substring(cursor);ModernChat.cursor=i;}}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(ModernChat.autoKey(key)){changed();return true;}
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){ModernChat.submit();onClose();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){onClose();return true;}
        if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN||key==GLFW.GLFW_KEY_HOME||key==GLFW.GLFW_KEY_END){ModernChat.pagingKey(key);return true;}
        String d=ChatInput.draft;int cursor=Math.clamp(ModernChat.cursor,0,d.length());boolean ctrl=(mods&GLFW.GLFW_MOD_CONTROL)!=0;
        switch(key){
            case GLFW.GLFW_KEY_LEFT->{if(ctrl)jumpWord(-1);else ModernChat.cursor=Math.max(0,cursor-1);}
            case GLFW.GLFW_KEY_RIGHT->{if(ctrl)jumpWord(1);else ModernChat.cursor=Math.min(d.length(),cursor+1);}
            case GLFW.GLFW_KEY_UP->ModernChat.history(-1);
            case GLFW.GLFW_KEY_DOWN->ModernChat.history(1);
            case GLFW.GLFW_KEY_DELETE->{if(cursor<d.length()){int end=cursor+1;if(ctrl){end=cursor;while(end<d.length()&&!space(d.charAt(end)))end++;while(end<d.length()&&space(d.charAt(end)))end++;}ChatInput.draft=d.substring(0,cursor)+d.substring(end);changed();}}
            case GLFW.GLFW_KEY_BACKSPACE->{
                if(d.isEmpty()&&!ModernChat.transport.targetLabel().isEmpty()){ModernChat.transport.clearTarget();return true;}
                if(ctrl)deleteWord();else if(cursor>0){ChatInput.draft=d.substring(0,cursor-1)+d.substring(cursor);ModernChat.cursor=cursor-1;}
                changed();}
            default->{if(pasteChord(key,mods))insert(clipboard());}
        }
        return true;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){ModernChat.wheel((int)px(mx),(int)py(my),dy);return true;}
    @Override public boolean mouseClicked(double mx,double my,int button){
        double x=px(mx),y=py(my);
        if(ModernChat.autoClick((int)x,(int)y)){changed();return true;}
        if(button!=0)return true;
        if(ModernChat.sendAt(x,y)){if(!ChatInput.draft.isEmpty()){ModernChat.submit();onClose();}return true;}
        if(ModernChat.inBox(x,y)){ModernChat.restartBlink();return true;}
        if(ModernChat.menuClick((int)x,(int)y))return true;
        onClose();CoreGui.click(minecraft.mouseHandler.xpos(),minecraft.mouseHandler.ypos(),button);return true;
    }
}
