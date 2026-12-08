package com.roblocraft.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.roblocraft.ui.TextLayout.*;

class TextLayoutTest {
    @Test void allSizesAndAlignmentsUseEngineLineBoxes(){
        for(int size=9;size<=48;size++)for(int lines=1;lines<=3;lines++)for(var xa:XAlign.values())for(var ya:YAlign.values()){
            var p=place(10,20,101,83,size,lines,37,xa,ya);
            int anchor=ya==YAlign.TOP?20:ya==YAlign.CENTER?62:103;
            int top=anchor-(ya==YAlign.TOP?0:ya==YAlign.CENTER?size*lines/2:size*lines);
            assertEquals(top+Math.round(984.0*(size+1)/1257),p.baseline());
            assertEquals(p.baseline()-7,p.y());
            assertEquals(xa==XAlign.LEFT?10:xa==XAlign.CENTER?43:74,p.x());
        }
    }
    @Test void knownAtlasCapAndBaselinePositions(){
        int[] sizes={12,14,18,24},asc={10,12,15,20},cap={7,8,10,13};
        for(int i=0;i<sizes.length;i++){
            assertEquals(asc[i],ascender(sizes[i]));
            var p=place(0,0,100,48,sizes[i],1,8,XAlign.LEFT,YAlign.CENTER);
            assertEquals(24-sizes[i]/2+asc[i]-cap[i],p.baseline()-cap[i]);
        }
    }
    @Test void wrappedLinesAdvanceByNominalSize(){
        var p=place(0,0,100,200,36,2,0,XAlign.CENTER,YAlign.CENTER);
        assertEquals(93,p.baseline());assertEquals(129,p.baseline()+36);
    }
    @Test void realDimensionFontSizeIsIndependentOfUiScale(){
        assertEquals(15*1000f/1257,emSize(14));
        var p=place(0,0,9,9,14,1,8,XAlign.CENTER,YAlign.CENTER);
        assertEquals(10,p.baseline());assertEquals(3,p.y());
    }
}
