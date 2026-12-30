package com.baggute.cheatclient.gui;

import com.baggute.cheatclient.UtilityClient;
import com.baggute.cheatclient.module.misc.Appearance;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Path;
import java.util.*;

/** Neutral editor chrome keeps unusual draft colors from obscuring the controls. */
public final class ThemesScreen extends Screen {
    private static final int BG=0xFF10141B, PANEL=0xFF191F29, LINE=0xFF2A3341, FG=0xFFE6EBF3, DIM=0xFF97A5B9, ACCENT=0xFF69CDE4;
    private static final int ROW=26;
    private enum Kind { COLOR, NUMBER, TEXT, CHOICE, TOGGLE }
    private record Field(String label,String key,Kind kind,double min,double max,boolean integer,boolean percent) {}
    private static Field color(String label,String key){return new Field(label,"colors."+key,Kind.COLOR,0,0,false,false);}
    private static Field number(String label,String key,double min,double max,boolean integer,boolean percent){return new Field(label,key,Kind.NUMBER,min,max,integer,percent);}
    private static final Field[][] GROUPS={
        {color("Background","background"),color("Panel","panel"),color("Accent","accent"),color("Text","text"),color("Muted text","dim"),color("Border","border"),
         color("Header / footer","header"),color("Sidebar","sidebar"),color("Input fields","input"),color("Selection","selection"),color("Slider track","track")},
        {new Field("Window style","style",Kind.CHOICE,0,0,false,false),number("Panel opacity","opacity",.55,1,false,true),
         number("Window corners","radius",0,16,true,false),number("Window border","borderWidth",0,3,true,false),
         number("Control corners","details.controlRadius",0,4,true,false),number("Control border","details.controlBorderWidth",0,1,true,false),
         number("Hover wash","hover",0,.5,false,true),number("Backdrop dimming","details.backdrop",0,.9,false,true),
         number("Accent animation","details.accentMotion",0,.5,false,true),new Field("Text shadow","details.textShadow",Kind.TOGGLE,0,0,false,false)},
        {new Field("Theme name","name",Kind.TEXT,0,0,false,false),new Field("Author label","author",Kind.TEXT,0,0,false,false)}
    };
    private static final List<String> STYLES=List.of("Flat","Rounded","Outlined","Glass");
    private record Layout(int x,int w,int ew,int right,int rw,int top,int bottom,boolean wide) {}
    private record Picker(int x,int y,int w,int h,int hueY) {}
    private final Screen parent;
    private final Appearance appearance;
    private final ThemeStore.Theme initial;
    private ThemeStore.Theme draft;
    private final List<String> presets;
    private final Deque<ThemeStore.Theme> history=new ArrayDeque<>();
    private List<Path> library=List.of();
    private final int[] scrolls=new int[3];
    private int group,preset=-1,libraryScroll,editing=-1,dragging=-1,colorDragging=-1,narrowView,rightView;
    private String input="",message="Edit a draft. Apply when ready.",colorKey;
    private boolean replaceInput,presetOpen,error;
    private double hue,saturation,value;

    public ThemesScreen(Screen parent) {
        super(Component.literal("Themes"));this.parent=parent;
        appearance=(Appearance)UtilityClient.moduleManager.getByName("Appearance");
        initial=draft=ThemeStore.capture(appearance);
        presets=appearance.palette.choices().stream().filter(name->!name.equals("Custom")).toList();
        preset=presets.indexOf(appearance.palette.get());refreshLibrary();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){Minecraft.getInstance().gui.setScreen(parent);}
    private Layout layout() {
        int x=Math.max(12,(width-880)/2),w=Math.max(120,Math.min(880,width-2*x));boolean wide=w>=600;
        int ew=wide?Math.max(272,Math.min(350,w*45/100)):w,right=wide?x+ew+20:x,rw=wide?w-ew-20:w;
        return new Layout(x,w,ew,right,rw,wide?94:116,height-55,wide);
    }
    private Field[] fields(){return GROUPS[group];}
    private void note(String text){message=text;error=false;}
    private void failure(Exception problem){message=problem.getMessage()==null?"Invalid theme value":problem.getMessage();error=true;}
    private void refreshLibrary(){try{library=ThemeStore.list(ThemeStore.directory());}catch(Exception problem){failure(problem);}}
    private JsonObject container(JsonObject root,String key){int split=key.indexOf('.');return split<0?root:root.getAsJsonObject(key.substring(0,split));}
    private String leaf(String key){int split=key.indexOf('.');return split<0?key:key.substring(split+1);}
    private String value(Field field){JsonObject root=ThemeStore.json(draft);return container(root,field.key()).get(leaf(field.key())).getAsString();}
    private void remember(){history.push(draft);while(history.size()>32)history.removeLast();}
    private boolean change(Field field,JsonPrimitive replacement,boolean saveUndo) {
        try{
            JsonObject root=ThemeStore.json(draft);container(root,field.key()).add(leaf(field.key()),replacement);
            ThemeStore.Theme next=ThemeStore.parse(root.toString());
            if(!next.equals(draft)){if(saveUndo)remember();draft=next;preset=-1;}
            note("Draft updated. Apply to use it.");return true;
        }catch(Exception problem){failure(problem);return false;}
    }
    private boolean commit() {
        if(editing<0)return true;Field field=fields()[editing];String entered=input.trim();JsonPrimitive replacement;
        try{
            if(field.kind()==Kind.COLOR)replacement=new JsonPrimitive(entered.startsWith("#")?entered:"#"+entered);
            else if(field.kind()==Kind.NUMBER){
                boolean percentage=entered.endsWith("%");entered=entered.replaceAll("(?i)(%|px)$","").trim();
                java.math.BigDecimal number=new java.math.BigDecimal(entered);
                if(field.percent()&&(percentage||number.doubleValue()>field.max()))number=number.divide(java.math.BigDecimal.valueOf(100));
                replacement=new JsonPrimitive(number);
            }else replacement=new JsonPrimitive(input);
            if(!change(field,replacement,true))return false;
            editing=-1;replaceInput=false;return true;
        }catch(Exception problem){failure(problem);return false;}
    }
    private void edit(int index){if(!commit())return;editing=index;input=value(fields()[index]);replaceInput=true;colorKey=null;}
    private String display(Field field) {
        if(field.kind()==Kind.NUMBER){double number=Double.parseDouble(value(field));return field.percent()?Math.round(number*100)+"%":field.integer()?Math.round(number)+"px":String.format(Locale.ROOT,"%.2f",number);}
        if(field.kind()==Kind.TOGGLE)return Boolean.parseBoolean(value(field))?"On":"Off";
        return value(field);
    }
    private void preset(int index) {
        if(presets.isEmpty())return;
        if(!commit())return;index=Math.floorMod(index,presets.size());Appearance sample=new Appearance();sample.palette.set(presets.get(index));
        var p=draft.palette();sample.style.set(p.style());sample.opacity.set(p.opacity());sample.radius.set(p.radius());sample.borderWidth.set(p.borderWidth());sample.hover.set(p.hover());
        sample.controlRadius.set(p.details().controlRadius());sample.controlBorderWidth.set(p.details().controlBorderWidth());sample.backdrop.set(p.details().backdrop());sample.accentMotion.set(p.details().accentMotion());sample.textShadow.set(p.details().textShadow());
        remember();draft=new ThemeStore.Theme(presets.get(index),draft.author(),ThemePalette.resolve(sample));preset=index;presetOpen=false;colorKey=null;
        note("Previewing "+draft.name()+". Your active theme has not changed.");
    }
    private void importClipboard() {
        if(!commit())return;
        try{
            String copied=Minecraft.getInstance().keyboardHandler.getClipboard().trim();
            if(copied.length()>ThemeStore.MAX_BYTES*2)throw new java.io.IOException("Theme clipboard input is too large");
            ThemeStore.Theme loaded=copied.startsWith(ThemeStore.PREFIX)||copied.startsWith(ThemeStore.EXTENDED_PREFIX)||copied.startsWith("{")
                    ?ThemeStore.decode(copied):ThemeStore.load(Path.of(copied.replaceAll("^\"|\"$","")));
            remember();draft=loaded;preset=-1;editing=-1;colorKey=null;note("Imported "+draft.name()+" as a draft.");
        }catch(Exception problem){failure(problem);}
    }
    private static boolean inside(double mx,double my,int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private void label(GuiGraphicsExtractor g,String text,int x,int y,int color,int room){g.text(font,font.plainSubstrByWidth(text,Math.max(1,room)),x,y,color,false);}
    private void smallButton(GuiGraphicsExtractor g,String text,int x,int y,int w,int h,boolean active,boolean hover){
        Ui.roundedFill(g,x,y,w,h,3,active?0xFF24434F:hover?0xFF293343:PANEL);
        if(active)g.fill(x+5,y+h-2,x+w-5,y+h-1,ACCENT);
        label(g,text,x+Math.max(4,(w-font.width(text))/2),y+(h-8)/2,active?ACCENT:FG,w-8);
    }
    /**
     * Vertical wash from a near-black crown to the editor background. Flat single
     * colour read as a screenshot of a form; this gives the pane a top edge without
     * a texture or a shader pass, and it costs one fill per four pixel band.
     */
    private void paintBackdrop(GuiGraphicsExtractor g){
        int crown=ThemePalette.blend(BG,0xFF000000,.45f);
        for(int y=0;y<height;y+=4)g.fill(0,y,width,Math.min(height,y+4),ThemePalette.blend(crown,BG,(float)y/Math.max(1,height)));
        g.fill(0,0,width,1,0xFF2A3341);
    }
    /** Grouping card for a pane. Purely visual: every hitbox still lives on the layout grid. */
    private void card(GuiGraphicsExtractor g,int x,int y,int w,int h,int radius){
        if(w<=0||h<=0)return;
        Ui.roundedFill(g,x,y,w,h,radius,PANEL);
        Ui.roundedOutline(g,x,y,w,h,radius,1,LINE);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        UiRenderer.refreshTheme();Layout l=layout();
        paintBackdrop(g);
        label(g,"Theme studio",l.x(),13,FG,l.w()-94);label(g,"Design, preview, and share",l.x(),29,DIM,l.w());
        g.fill(l.x(),36,l.x()+l.w(),37,LINE);
        smallButton(g,"Undo",l.x()+l.w()-82,10,38,18,false,inside(mx,my,l.x()+l.w()-82,10,38,18));
        smallButton(g,"Back",l.x()+l.w()-38,10,38,18,false,inside(mx,my,l.x()+l.w()-38,10,38,18));
        if(l.wide()){
            card(g,l.x()-7,l.top()-7,l.ew()+7,l.bottom()-l.top()+14,6);
            drawPreset(g,l,mx,my,43);drawGroups(g,l,mx,my,69);
            drawFields(g,l,mx,my);
            smallButton(g,"Preview",l.right(),43,72,19,rightView==0,inside(mx,my,l.right(),43,72,19));
            smallButton(g,"Library",l.right()+78,43,72,19,rightView==1,inside(mx,my,l.right()+78,43,72,19));
            card(g,l.right()-7,69,l.rw()+14,l.bottom()-76,6);
            if(rightView==1)drawLibrary(g,l,mx,my,76);else if(colorKey!=null)drawPicker(g,l,mx,my,76);else drawPreview(g,l.right(),76,l.rw(),Math.max(72,Math.min(220,l.bottom()-110)));
        }else{
            String[] views={"Edit","Preview","Library"};int tab=l.w()/3;
            for(int i=0;i<3;i++)smallButton(g,views[i],l.x()+i*tab,43,tab-4,19,narrowView==i,inside(mx,my,l.x()+i*tab,43,tab-4,19));
            if(narrowView==0){drawPreset(g,l,mx,my,69);drawGroups(g,l,mx,my,93);drawFields(g,l,mx,my);}
            else if(narrowView==2)drawLibrary(g,l,mx,my,76);
            else if(colorKey!=null)drawPicker(g,l,mx,my,76);
            else drawPreview(g,l.x(),76,l.w(),Math.max(72,l.bottom()-100));
        }
        card(g,l.x()-7,height-45,l.w()+14,31,6);
        String[] actions={"APPLY","SAVE","COPY CODE","IMPORT"};int bw=l.w()/4;
        for(int i=0;i<4;i++)smallButton(g,actions[i],l.x()+i*bw,height-38,bw-5,20,i==0,inside(mx,my,l.x()+i*bw,height-38,bw-5,20));
        label(g,message==null?"Invalid theme":message,l.x(),height-13,error?0xFFEBA88E:DIM,l.w());
        if(presetOpen)drawPresets(g,l,mx,my);
    }
    private void drawPreset(GuiGraphicsExtractor g,Layout l,int mx,int my,int y){
        smallButton(g,"<",l.x(),y,20,18,false,inside(mx,my,l.x(),y,20,18));
        smallButton(g,">",l.x()+l.ew()-20,y,20,18,false,inside(mx,my,l.x()+l.ew()-20,y,20,18));
        label(g,"Preset: "+(preset<0?"Custom":presets.get(preset)),l.x()+28,y+5,FG,l.ew()-58);
        g.fill(l.x()+25,y+17,l.x()+l.ew()-25,y+18,LINE);
    }
    private void drawGroups(GuiGraphicsExtractor g,Layout l,int mx,int my,int y){
        String[] names={"Colors","Shape","Details"};int tw=Math.min(66,(l.ew()-48)/3);
        for(int i=0;i<3;i++)smallButton(g,names[i],l.x()+i*tw,y,tw-4,18,group==i,inside(mx,my,l.x()+i*tw,y,tw-4,18));
        smallButton(g,"Reset",l.x()+l.ew()-42,y,42,18,false,inside(mx,my,l.x()+l.ew()-42,y,42,18));
    }
    private int visible(Layout l){return Math.max(1,(l.bottom()-l.top())/ROW);}
    private int sliderX(Layout l){return l.x()+l.ew()*54/100;}
    private int sliderWidth(Layout l){return Math.max(24,l.x()+l.ew()-55-sliderX(l));}
    private void drawFields(GuiGraphicsExtractor g,Layout l,int mx,int my){
        Field[] fields=fields();int visible=visible(l);scrolls[group]=Math.min(scrolls[group],Math.max(0,fields.length-visible));
        g.enableScissor(l.x(),l.top(),l.x()+l.ew(),Math.max(l.top(),l.bottom()));
        try{
            for(int i=scrolls[group];i<fields.length&&i<scrolls[group]+visible;i++){
                Field field=fields[i];int y=l.top()+(i-scrolls[group])*ROW;boolean hover=inside(mx,my,l.x(),y,l.ew()-4,ROW-2);
                if(hover||editing==i)Ui.roundedFill(g,l.x(),y,l.ew()-4,ROW-2,3,0xFF19212C);
                g.fill(l.x()+3,y+ROW-2,l.x()+l.ew()-7,y+ROW-1,editing==i?ACCENT:LINE);
                label(g,field.label(),l.x()+5,y+6,DIM,l.ew()/2-12);
                int right=l.x()+l.ew()-10;
                if(editing==i){
                    String shown=input+(replaceInput?"":((System.currentTimeMillis()/450)&1)==0?"_":"");
                    label(g,shown,l.x()+l.ew()/2,y+6,FG,l.ew()/2-12);continue;
                }
                String shown=display(field);
                if(field.kind()==Kind.COLOR){
                    int color=Integer.parseUnsignedInt(value(field).substring(1),16)|0xFF000000;
                    Ui.roundedFill(g,right-9,y+5,10,10,2,color);
                    label(g,shown,right-20-font.width(shown),y+6,FG,l.ew()/2-24);
                }else if(field.kind()==Kind.NUMBER){
                    double number=Double.parseDouble(value(field)),fraction=(number-field.min())/(field.max()-field.min());
                    int sx=sliderX(l),sw=sliderWidth(l);g.fill(sx,y+17,sx+sw,y+19,LINE);g.fill(sx,y+17,sx+(int)Math.round(sw*fraction),y+19,ACCENT);
                    int knob=sx+(int)Math.round(sw*fraction);Ui.roundedFill(g,knob-2,y+14,4,8,2,ACCENT);
                    label(g,shown,right-font.width(shown),y+6,FG,48);
                }else if(field.kind()==Kind.TOGGLE){
                    boolean on=Boolean.parseBoolean(value(field));Ui.roundedFill(g,right-22,y+5,24,12,6,on?0xFF327B90:LINE);Ui.roundedFill(g,right-(on?9:19),y+7,8,8,4,FG);
                }else label(g,shown,l.x()+l.ew()/2,y+6,field.kind()==Kind.CHOICE?ACCENT:FG,l.ew()/2-12);
            }
        }finally{g.disableScissor();}
        if(fields.length>visible){int h=Math.max(20,(l.bottom()-l.top())*visible/fields.length),travel=l.bottom()-l.top()-h,yy=l.top()+travel*scrolls[group]/Math.max(1,fields.length-visible);g.fill(l.x()+l.ew()-2,yy,l.x()+l.ew(),yy+h,0xFF4C5D72);}
    }
    private void drawPreview(GuiGraphicsExtractor g,int x,int y,int w,int h){
        var p=ThemePalette.sanitize(draft.palette());var d=p.details();int radius=p.style().equals("Rounded")||p.style().equals("Glass")?p.radius():0,alpha=(int)Math.round(p.opacity()*255);
        for(int iy=0;iy<h;iy+=12)for(int ix=0;ix<w;ix+=12)g.fill(x+ix,y+iy,x+Math.min(w,ix+12),y+Math.min(h,iy+12),((ix+iy)/12)%2==0?0xFF232B35:0xFF2B3541);
        Ui.roundedFill(g,x,y,w,h,radius,(alpha<<24)|(p.background()&0xFFFFFF));
        Ui.roundedOutline(g,x,y,w,h,radius,p.borderWidth(),p.border());
        int pad=Math.max(5,Math.min(10,w/40));
        g.fill(x+pad,y+pad,x+w-pad,y+23,d.header());g.text(font,font.plainSubstrByWidth(draft.name(),w-pad*2-8),x+pad+4,y+pad+4,p.text(),d.textShadow());
        int sy=y+30,bottom=y+h-23,side=Math.min(72,w/4);g.fill(x+pad,sy,x+pad+side,bottom,d.sidebar());
        g.text(font,"Themes",x+pad+5,sy+8,p.accent(),d.textShadow());if(h>125)g.text(font,"Modules",x+pad+5,sy+28,p.dim(),d.textShadow());
        int px=x+pad+side+8,pw=x+w-pad-px,ph=Math.max(20,bottom-sy);
        Ui.roundedFill(g,px,sy,pw,ph,Math.min(radius,5),(alpha<<24)|(p.panel()&0xFFFFFF));
        g.text(font,font.plainSubstrByWidth("Enabled module",pw-12),px+6,sy+7,p.accent(),d.textShadow());
        if(ph>42){
            Ui.roundedFill(g,px+5,sy+23,pw-10,20,d.controlRadius(),ThemePalette.blend(p.panel(),d.selection(),(float)p.hover()));
            g.text(font,font.plainSubstrByWidth("Hovered setting",pw-18),px+9,sy+29,p.text(),d.textShadow());
        }
        if(ph>72){
            Ui.roundedFill(g,px+6,sy+53,pw-12,17,d.controlRadius(),d.input());Ui.roundedOutline(g,px+6,sy+53,pw-12,17,d.controlRadius(),d.controlBorderWidth(),p.border());
            g.text(font,font.plainSubstrByWidth("Search / input",pw-22),px+11,sy+58,p.dim(),d.textShadow());
        }
        if(ph>98){g.fill(px+8,bottom-14,px+pw-8,bottom-12,d.track());g.fill(px+8,bottom-14,px+pw/2,bottom-12,p.accent());}
        int[] swatches={p.background(),p.panel(),p.accent(),p.text(),p.dim(),p.border()};int size=Math.max(7,Math.min(14,(w-20)/12)),gap=size+5;
        for(int i=0;i<swatches.length;i++)Ui.roundedFill(g,x+pad+i*gap,y+h-17,size,9,2,swatches[i]);
        label(g,p.style()+" / "+Math.round(p.opacity()*100)+"% opacity",x,y+h+10,DIM,w);
    }
    private void drawLibrary(GuiGraphicsExtractor g,Layout l,int mx,int my,int top){
        label(g,"Saved themes",l.right(),top,FG,l.rw()-50);smallButton(g,"Folder",l.right()+l.rw()-46,top-4,46,18,false,inside(mx,my,l.right()+l.rw()-46,top-4,46,18));
        int start=top+24,rows=Math.max(1,(l.bottom()-start)/22);libraryScroll=Math.min(libraryScroll,Math.max(0,library.size()-rows));
        for(int i=libraryScroll;i<library.size()&&i<libraryScroll+rows;i++){
            int yy=start+(i-libraryScroll)*22;boolean hover=inside(mx,my,l.right(),yy,l.rw(),20);
            if(hover)Ui.roundedFill(g,l.right(),yy,l.rw(),20,3,PANEL);
            label(g,library.get(i).getFileName().toString().replaceFirst("^theme-","").replaceFirst("\\.json$",""),l.right()+5,yy+6,FG,l.rw()-12);
            g.fill(l.right()+4,yy+21,l.right()+l.rw()-4,yy+22,LINE);
        }
        if(library.isEmpty())label(g,"Save a theme to add it here.",l.right(),start+5,DIM,l.rw());
    }
    private int presetTop(Layout l){int rows=(presets.size()+1)/2;return Math.min(l.wide()?64:90,l.bottom()-rows*18);}
    private void drawPresets(GuiGraphicsExtractor g,Layout l,int mx,int my){
        int top=presetTop(l),cw=l.ew()/2,rows=(presets.size()+1)/2;Ui.roundedFill(g,l.x(),top,l.ew(),rows*18,4,PANEL);Ui.roundedOutline(g,l.x(),top,l.ew(),rows*18,4,1,LINE);
        for(int i=0;i<presets.size();i++){int xx=l.x()+(i%2)*cw,yy=top+(i/2)*18;if(inside(mx,my,xx,yy,cw,18))g.fill(xx+2,yy+1,xx+cw-2,yy+17,0xFF2A3B4B);label(g,presets.get(i),xx+6,yy+5,i==preset?ACCENT:FG,cw-12);}
    }
    private Picker picker(Layout l,int top){int w=Math.max(80,Math.min(240,l.rw()-20)),h=Math.max(48,Math.min(126,l.bottom()-top-66));return new Picker(l.right()+(l.rw()-w)/2,top+24,w,h,top+24+h+10);}
    private void openPicker(Field field,Layout l){
        if(!commit())return;colorKey=field.key();int color=Integer.parseUnsignedInt(value(field).substring(1),16);
        double r=((color>>16)&255)/255.0,g=((color>>8)&255)/255.0,b=(color&255)/255.0,max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b)),delta=max-min;
        hue=delta==0?0:max==r?((g-b)/delta+6)%6/6:max==g?((b-r)/delta+2)/6:((r-g)/delta+4)/6;saturation=max==0?0:delta/max;value=max;
        rightView=0;if(!l.wide())narrowView=1;note("Drag the color square or hue strip. Apply when ready.");
    }
    private static int hsv(double h,double s,double v){
        double phase=h*6,f=phase-Math.floor(phase),p=v*(1-s),q=v*(1-f*s),t=v*(1-(1-f)*s);double[] rgb=switch(Math.floorMod((int)Math.floor(phase),6)){case 0->new double[]{v,t,p};case 1->new double[]{q,v,p};case 2->new double[]{p,v,t};case 3->new double[]{p,q,v};case 4->new double[]{t,p,v};default->new double[]{v,p,q};};
        return 0xFF000000|((int)Math.round(rgb[0]*255)<<16)|((int)Math.round(rgb[1]*255)<<8)|(int)Math.round(rgb[2]*255);
    }
    private void drawPicker(GuiGraphicsExtractor g,Layout l,int mx,int my,int top){
        Picker p=picker(l,top);String name=Arrays.stream(GROUPS[0]).filter(field->field.key().equals(colorKey)).findFirst().orElseThrow().label();
        label(g,name,l.right(),top,FG,l.rw()-26);smallButton(g,"x",l.right()+l.rw()-20,top-4,20,18,false,inside(mx,my,l.right()+l.rw()-20,top-4,20,18));
        for(int gy=0;gy<24;gy++)for(int gx=0;gx<32;gx++)g.fill(p.x()+p.w()*gx/32,p.y()+p.h()*gy/24,p.x()+p.w()*(gx+1)/32,p.y()+p.h()*(gy+1)/24,hsv(hue,gx/31.0,1-gy/23.0));
        int xx=p.x()+(int)Math.round(saturation*(p.w()-1)),yy=p.y()+(int)Math.round((1-value)*(p.h()-1));g.fill(xx-2,yy-2,xx+3,yy+3,0xFF000000);g.fill(xx-1,yy-1,xx+2,yy+2,FG);
        for(int i=0;i<48;i++)g.fill(p.x()+p.w()*i/48,p.hueY(),p.x()+p.w()*(i+1)/48,p.hueY()+8,hsv(i/48.0,1,1));
        int marker=p.x()+(int)Math.round(hue*(p.w()-1));g.fill(marker,p.hueY()-2,marker+2,p.hueY()+10,FG);
        label(g,ThemeStore.hex(hsv(hue,saturation,value))+" / drag to preview",p.x(),p.hueY()+18,DIM,p.w());
    }
    private void pickerValue(Layout l,double mx,double my){
        Picker p=picker(l,l.wide()?76:76);
        if(colorDragging==0){saturation=Math.max(0,Math.min(1,(mx-p.x())/Math.max(1,p.w()-1)));value=1-Math.max(0,Math.min(1,(my-p.y())/Math.max(1,p.h()-1)));}
        else hue=Math.max(0,Math.min(.999999,(mx-p.x())/Math.max(1,p.w()-1)));
        Field field=Arrays.stream(GROUPS[0]).filter(item->item.key().equals(colorKey)).findFirst().orElseThrow();change(field,new JsonPrimitive(ThemeStore.hex(hsv(hue,saturation,value))),false);
    }
    private void sliderValue(Layout l,int index,double mx){
        Field field=fields()[index];double fraction=Math.max(0,Math.min(1,(mx-sliderX(l))/sliderWidth(l))),number=field.min()+fraction*(field.max()-field.min());
        number=field.integer()?Math.rint(number):Math.round(number*100)/100.0;change(field,new JsonPrimitive(number),false);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubled){
        Layout l=layout();double mx=event.x(),my=event.y();
        if(presetOpen){int top=presetTop(l),cw=l.ew()/2,index=(int)((my-top)/18)*2+(mx<l.x()+cw?0:1);if(inside(mx,my,l.x(),top,l.ew(),((presets.size()+1)/2)*18)){if(index>=0&&index<presets.size())preset(index);return true;}presetOpen=false;}
        if(inside(mx,my,l.x()+l.w()-38,10,38,18)){if(commit())onClose();return true;}
        if(inside(mx,my,l.x()+l.w()-82,10,38,18)){undo();return true;}
        if(inside(mx,my,l.x(),height-38,l.w(),20)){
            if(!commit())return true;int action=(int)((mx-l.x())/(l.w()/4));
            try{switch(action){
                case 0->{ThemeStore.apply(draft,appearance);UtilityClient.saveConfig();note("Applied "+draft.name()+".");}
                case 1->{Path file=ThemeStore.save(draft,ThemeStore.directory());refreshLibrary();note("Saved "+file.getFileName()+".");}
                case 2->{Minecraft.getInstance().keyboardHandler.setClipboard(ThemeStore.encode(draft));note("Theme code copied.");}
                case 3->importClipboard();default->{}
            }}catch(Exception problem){failure(problem);}return true;
        }
        if(!l.wide()&&inside(mx,my,l.x(),43,l.w(),19)){if(commit()){narrowView=Math.min(2,(int)((mx-l.x())/(l.w()/3)));colorKey=null;}return true;}
        if(l.wide()&&inside(mx,my,l.right(),43,150,19)){rightView=mx<l.right()+75?0:1;colorKey=null;return true;}
        boolean editor=l.wide()||narrowView==0;int py=l.wide()?43:69,gy=l.wide()?69:93;
        if(editor&&inside(mx,my,l.x(),py,l.ew(),18)){if(mx<l.x()+22)preset(preset-1);else if(mx>=l.x()+l.ew()-22)preset(preset+1);else if(commit())presetOpen=true;return true;}
        if(editor&&inside(mx,my,l.x(),gy,l.ew(),18)){
            if(!commit())return true;
            if(mx>=l.x()+l.ew()-44){remember();draft=initial;preset=-1;colorKey=null;note("Draft reset to the theme at editor opening.");}
            else{int tw=Math.min(66,(l.ew()-48)/3);group=Math.min(2,(int)((mx-l.x())/tw));editing=-1;colorKey=null;}return true;
        }
        if(editor&&inside(mx,my,l.x(),l.top(),l.ew(),Math.max(0,l.bottom()-l.top()))){
            int index=(int)((my-l.top())/ROW)+scrolls[group];if(index>=fields().length||index>=scrolls[group]+visible(l))return true;Field field=fields()[index];
            if(field.kind()==Kind.CHOICE){if(commit())change(field,new JsonPrimitive(STYLES.get(Math.floorMod(STYLES.indexOf(draft.palette().style())+(event.button()==1?-1:1),STYLES.size()))),true);}
            else if(field.kind()==Kind.TOGGLE){if(commit())change(field,new JsonPrimitive(!Boolean.parseBoolean(value(field))),true);}
            else if(field.kind()==Kind.COLOR&&mx>=l.x()+l.ew()-27)openPicker(field,l);
            else if(field.kind()==Kind.NUMBER&&mx>=sliderX(l)&&mx<l.x()+l.ew()-50){if(commit()){remember();dragging=index;sliderValue(l,index,mx);}}
            else edit(index);
            return true;
        }
        boolean libraryShown=l.wide()?rightView==1:narrowView==2;
        if(libraryShown&&inside(mx,my,l.right()+l.rw()-46,72,46,18)){try{java.nio.file.Files.createDirectories(ThemeStore.directory());net.minecraft.util.Util.getPlatform().openPath(ThemeStore.directory());}catch(Exception problem){failure(problem);}return true;}
        if(libraryShown&&inside(mx,my,l.right(),100,l.rw(),Math.max(0,l.bottom()-100))){
            int index=(int)((my-100)/22)+libraryScroll;if(index<library.size()&&commit())try{ThemeStore.Theme loaded=ThemeStore.load(library.get(index));remember();draft=loaded;preset=-1;rightView=0;narrowView=1;note("Previewing "+draft.name()+".");}catch(Exception problem){failure(problem);}return true;
        }
        if(colorKey!=null&&(l.wide()?rightView==0:narrowView==1)){
            if(inside(mx,my,l.right()+l.rw()-20,72,20,18)){colorKey=null;return true;}
            Picker p=picker(l,76);
            if(inside(mx,my,p.x(),p.y(),p.w(),p.h())||inside(mx,my,p.x(),p.hueY(),p.w(),8)){remember();colorDragging=my<p.hueY()?0:1;pickerValue(l,mx,my);return true;}
        }
        if(editing>=0)commit();return super.mouseClicked(event,doubled);
    }
    private void undo(){editing=-1;colorKey=null;dragging=colorDragging=-1;if(history.isEmpty()){note("No earlier draft changes.");return;}draft=history.pop();preset=-1;note("Undid the last draft change.");}
    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy){if(dragging>=0){sliderValue(layout(),dragging,event.x());return true;}if(colorDragging>=0&&colorKey!=null){pickerValue(layout(),event.x(),event.y());return true;}return super.mouseDragged(event,dx,dy);}
    @Override public boolean mouseReleased(MouseButtonEvent event){if(dragging>=0||colorDragging>=0){dragging=colorDragging=-1;return true;}return super.mouseReleased(event);}
    @Override public boolean keyPressed(KeyEvent event){
        int key=event.key();boolean control=(event.modifiers()&GLFW.GLFW_MOD_CONTROL)!=0;
        if(key==GLFW.GLFW_KEY_ESCAPE){if(presetOpen)presetOpen=false;else if(editing>=0)editing=-1;else if(colorKey!=null)colorKey=null;else onClose();return true;}
        if(control&&key==GLFW.GLFW_KEY_Z){undo();return true;}
        if(control&&key==GLFW.GLFW_KEY_V){if(editing<0)importClipboard();else{String pasted=Minecraft.getInstance().keyboardHandler.getClipboard().trim();if(pasted.length()>128)note("Field input is too long.");else{input=pasted;replaceInput=false;}}return true;}
        if(editing>=0){
            if(control&&key==GLFW.GLFW_KEY_A){replaceInput=true;return true;}
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){commit();return true;}
            if(key==GLFW.GLFW_KEY_TAB){int next=(editing+1)%fields().length;if(commit())edit(next);return true;}
            if(key==GLFW.GLFW_KEY_BACKSPACE){if(replaceInput)input="";else if(!input.isEmpty())input=input.substring(0,input.offsetByCodePoints(input.length(),-1));replaceInput=false;return true;}
        }
        return super.keyPressed(event);
    }
    @Override public boolean charTyped(CharacterEvent event){if(editing>=0&&event.codepoint()>=32&&event.codepoint()!=127){if(replaceInput){input="";replaceInput=false;}if(input.length()<128)input+=event.codepointAsString();return true;}return false;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        Layout l=layout();int step=(int)Math.signum(vertical);
        if((l.wide()&&x<l.right())||(!l.wide()&&narrowView==0))scrolls[group]=Math.max(0,Math.min(Math.max(0,fields().length-visible(l)),scrolls[group]-step));
        else if(l.wide()?rightView==1:narrowView==2)libraryScroll=Math.max(0,libraryScroll-step);
        return true;
    }
}
