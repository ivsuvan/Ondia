package es.ivsu.ondia;

import android.content.res.Configuration;
import org.json.JSONObject;

/** Recursos compartidos entre el arranque, el aviso de reproducción y el panel desplegado. */
enum PlayerLook {
    CLASSIC("classic",R.drawable.wave,R.drawable.live_tracker,0xff111113,0xfff6f5f2,0xffff855e,0xffb83716),
    SURCO("surco",R.drawable.chip_surco,R.drawable.tracker_surco,0xff1b1916,0xfff4eee0,0xfff4be6f,0xff954213),
    PULSO("pulso",R.drawable.chip_pulso,R.drawable.tracker_pulso,0xff10120e,0xfff1f3e9,0xffd2ff36,0xff425815),
    PRISMA("prisma",R.drawable.chip_prisma,R.drawable.tracker_prisma,0xff100f18,0xfff3f0fa,0xffcbb6ff,0xff6633a5),
    CINTA("cinta",R.drawable.chip_cinta,R.drawable.tracker_cinta,0xff1e2225,0xffe5e5df,0xffff9168,0xffab3815),
    CYBER("cyber",R.drawable.chip_cyber,R.drawable.tracker_cyber,0xff111112,0xfff4f2e9,0xffc4ff47,0xff466100),
    BRISA("brisa",R.drawable.chip_brisa,R.drawable.tracker_brisa,0xff12283b,0xfffff9e9,0xff8ee6f3,0xff146575),
    PIXEL("pixel",R.drawable.chip_pixel,R.drawable.tracker_pixel,0xff24252b,0xffe5e3dd,0xffffd25a,0xff815200),
    LINDE("linde",R.drawable.chip_linde,R.drawable.tracker_linde,0xff251829,0xfffbf2da,0xffebcb88,0xff815120),
    IPOD("ipod",R.drawable.chip_ipod,R.drawable.tracker_ipod,0xff292c31,0xffe6e9ed,0xff2286ec,0xff095dbc),
    WINAMP("winamp",R.drawable.chip_winamp,R.drawable.tracker_winamp,0xff292941,0xffb9becb,0xff00ff00,0xff005916);

    final String id;
    final int icon,tracker;
    private final int night,day,bright,deep;

    PlayerLook(String id,int icon,int tracker,int night,int day,int bright,int deep){
        this.id=id;this.icon=icon;this.tracker=tracker;
        this.night=night;this.day=day;this.bright=bright;this.deep=deep;
    }
    static PlayerLook find(String id){
        for(PlayerLook look:values())if(look.id.equals(id))return look;
        return CLASSIC;
    }
    static boolean light(JSONObject options,int uiMode){
        String mode=options.optString("theme","dark");
        return "light".equals(mode)||("system".equals(mode)&&
                (uiMode&Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES);
    }
    int background(boolean light){return light?day:night;}
    int text(boolean light){
        switch(this){
            case CYBER:return light?0xff141412:0xfffff9f3;
            case BRISA:return light?0xff1a364b:0xfffff8e9;
            case PIXEL:return light?0xff21222b:0xfffaf9ef;
            case LINDE:return light?0xff302034:0xfffff2d6;
            default:return light?0xff17191d:0xffffffff;
        }
    }
    int accent(boolean light,String accent){
        switch(accent){
            case "aqua":return light?0xff006e66:0xff56d8ca;
            case "rose":return light?0xffb1275b:0xffff89ae;
            case "violet":return light?0xff6740b9:0xffb79aff;
            case "amber":return light?0xff934e00:0xffffbf56;
            case "coral":return light?0xffb83716:0xffff855e;
            default:return light?deep:bright;
        }
    }
}
