package com.baggute.cheatclient;

import com.baggute.cheatclient.gui.ThemePalette;
import com.baggute.cheatclient.gui.ThemeStore;
import com.baggute.cheatclient.module.misc.Appearance;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;

public final class ThemeShareChecks {
    public static void run() throws Exception {
        Appearance original=new Appearance();original.palette.set("Cyberpunk");original.style.set("Glass");original.themeName.set("Community Rose");original.author.set("Theme creator");
        original.opacity.set(.72);original.radius.set(11);original.borderWidth.set(3);original.hover.set(.32);
        original.customDetailColors.set(true);original.header.set(0xFF231B35);original.sidebar.set(0xFF120A1F);original.input.set(0xFF281641);original.selection.set(0xFFD89AFF);original.track.set(0xFF4A355D);
        original.controlRadius.set(4);original.controlBorderWidth.set(0);original.backdrop.set(.36);original.accentMotion.set(.2);original.textShadow.set(true);
        var theme=ThemeStore.capture(original);String code=ThemeStore.encode(theme);
        require(code.length()<2000,"share code fits a normal Discord message");
        require(ThemeStore.decode(code).equals(theme),"theme code retains colors and advanced controls");
        require(code.startsWith(ThemeStore.EXTENDED_PREFIX),"extended controls use versioned share codes");
        require(ThemeStore.decode(ThemeStore.json(theme).toString()).equals(theme),"editable JSON roundtrip");
        Appearance target=new Appearance();ThemeStore.apply(theme,target);
        require(ThemeStore.capture(target).equals(theme),"applied shared theme has exact appearance and metadata");
        var legacyJson=ThemeStore.json(theme);legacyJson.addProperty("format",1);legacyJson.remove("details");
        for(String key:List.of("header","sidebar","input","selection","track"))legacyJson.getAsJsonObject("colors").remove(key);
        String legacyCode=ThemeStore.PREFIX+Base64.getUrlEncoder().withoutPadding().encodeToString(legacyJson.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var importedLegacy=ThemeStore.decode(legacyCode);
        require(importedLegacy.palette().background()==theme.palette().background()&&importedLegacy.palette().style().equals(theme.palette().style()),"old theme codes preserve original palette and style");
        require(importedLegacy.palette().details().controlRadius()==2&&importedLegacy.palette().details().controlBorderWidth()==1&&!importedLegacy.palette().details().textShadow(),"old themes receive compact controls and unshadowed text");
        Appearance legacy=new Appearance();legacy.palette.set("Custom");legacy.background.set(0xFFF0F0F0);legacy.text.set(0xFF101010);
        require(ThemePalette.resolve(legacy).panel()==ThemePalette.blend(legacy.background.get(),legacy.text.get(),.06f),"older custom profiles keep their derived panel colors");
        for(String field:List.of("format","opacity","radius","borderWidth","hover")) {
            var bad=ThemeStore.json(theme);bad.addProperty(field,field.equals("radius")?2.5:100);reject(bad.toString());
        }
        var bad=ThemeStore.json(theme);bad.addProperty("style","RemoteScript");reject(bad.toString());
        bad=ThemeStore.json(theme);bad.getAsJsonObject("details").addProperty("controlBorderWidth",2);reject(bad.toString());
        bad=ThemeStore.json(theme);bad.getAsJsonObject("details").addProperty("controlRadius",8);reject(bad.toString());
        bad=ThemeStore.json(theme);bad.getAsJsonObject("details").addProperty("textShadow","yes");reject(bad.toString());
        bad=ThemeStore.json(theme);bad.addProperty("modules","not theme data");reject(bad.toString());
        bad=ThemeStore.json(theme);bad.getAsJsonObject("colors").addProperty("accent","javascript:alert(1)");reject(bad.toString());
        bad=ThemeStore.json(theme);bad.getAsJsonObject("colors").remove("panel");reject(bad.toString());
        bad=ThemeStore.json(theme);bad.addProperty("name","x".repeat(49));reject(bad.toString());
        reject("UCTHEME1:@@@@");reject("x".repeat(ThemeStore.MAX_BYTES*2+1));
        Path folder=Files.createTempDirectory("uc-theme-library-");
        try {
            var escaped=new ThemeStore.Theme("../outside",theme.author(),theme.palette());
            Path saved=ThemeStore.save(escaped,folder);
            require(saved.toAbsolutePath().normalize().startsWith(folder.toAbsolutePath().normalize()),"theme names cannot escape the library");
            require(ThemeStore.load(saved).equals(escaped),"saved theme reloads exactly");
            require(ThemeStore.list(folder).equals(List.of(saved)),"local library shows JSON themes");
            ThemeStore.save(escaped,folder);
            try(var files=Files.list(folder)){require(files.count()==1,"repeat save replaces without staging leftovers");}
        } finally { try(var files=Files.walk(folder)){for(Path file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);} }
        Set<Integer> backgrounds=new HashSet<>();
        for(String name:original.palette.choices())if(!name.equals("Custom")){original.palette.set(name);backgrounds.add(ThemePalette.resolve(original).background());}
        require(backgrounds.size()==16,"sixteen distinct preset palettes");
        System.out.println("PASS: sixteen palettes, theme code/JSON roundtrip, exact advanced settings, rejected malformed imports and bounded atomic theme library");
    }
    private static void reject(String text)throws Exception {try{ThemeStore.decode(text);throw new AssertionError("invalid theme accepted");}catch(IOException expected){}}
    private static void require(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
