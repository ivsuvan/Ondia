package es.ivsu.ondia;

/** Se puede ejecutar con un JDK sin SDK ni datos personales. */
public final class TestLyricCue {
    private static int checked;
    private static void test(String input,int offset,int expected){
        int actual=LyricCue.firstMs(input,offset,180000,"Prueba","Tema");
        if(actual!=expected)throw new AssertionError(input+" → "+actual+" ms, se esperaba "+expected);
        checked++;
    }
    public static void main(String[] args){
        test("Sin sincronizar",0,-1);
        test("[00:02.03]...\n[00:03.510]♪♫\n[00:05.202]Luz en la ventana",0,5202);
        test("[00:11.32]<00:11.785>Todo <00:12.98>cambia",0,11785);
        test("[00:01.00]Canto <00:03.00>sin esperar",0,1000);
        test("[00:00.00]<00:00.00>♪ <00:05.2>Una <00:05.8>flor",0,5200);
        test("[ti:Canción]\n[by:Ondia]\n[00:00][Intro]\n[00:01](Instrumental)\n[00:02]Letra: Persona\n[00:03]Synced by Alguien\n[00:06][Verso 1: Artista]\n[00:14.021]Mi canción",0,14021);
        test("[00:00]作词: 某人\n[00:12.5]欢迎",0,12500);
        test("[00:08.12][00:14.92]Coro",0,8120);
        test("[00:23][00:10]<00:23.820>Van <00:24>y vuelven",0,10820);
        test("[00:19.1]Más tarde\n[00:05.250]Antes",0,5250);
        test("﻿[offset: +1500]\r\n[00:09.2]Luz",500,7200);
        test("[offset:-1500]\n[00:09.2]Luz",-500,11200);
        test("[00:00]Canto",0,0);
        test("[00:01.3]No hay hueco",2100,0);
        test("<00:09,52>Viento <00:10>del sur",100,9420);
        test("[00:00]…\n[00:10](oh, oh)",0,10000);
        test("Primera línea incompleta\n[00:11.2]Segundo verso",0,0);
        test("[00:99.1]Tiempo incorrecto\n[00:12.03]Otro verso",0,0);
        test("[00:00][Instrumental]\n[00:03]♪\n[00:15]",0,-1);
        test("[06:00.23]Más allá del final",0,0);
        test("[00:00.029]Llamada",0,29);
        test("[00:03:120]Todo vuelve",0,3120);
        test("[00:01:14.805]Horizonte",0,74805);
        test("[00:00]Prueba – Tema\n[00:01]Music: Ejemplo\n[00:08.45]Canta",0,8450);
        test("[00:00]Tema\n[00:08.45]Canta",0,0);
        System.out.println(checked+" pruebas de inicio de voz superadas");
    }
}
