// Adapted for HyperMorph from HyperSpring. Copyright 2026 HyperSpring contributors. Apache-2.0.
// Modified namespace, settings and integration. See assets/hyperspring for license, revision and notices.
package dev.spider.hypermorph.fx;

import dev.spider.hypermorph.fx.xp.XposedBridge;

/**
 * Arranque de HyperSpring en cada proceso enganchado. Lo llaman las dos entradas del módulo:
 * {@link LegacyEntry} (API clásica de Xposed, 93) y {@link ModernEntry} (libxposed, API 102).
 * Reúne lo que antes eran tres módulos:
 * <ul>
 * <li>com.miui.home: animaciones del escritorio (antes Ice Home).</li>
 * <li>com.android.systemui: telón al cambiar de pantalla (antes Telón) y cristal y apertura del
 * centro de control (antes KashiPlus, con miui.systemui.plugin).</li>
 * </ul>
 * Si sigue instalado alguno de los módulos viejos, su parte no se carga aquí (dos ganchos sobre lo
 * mismo romperían la interfaz).
 */
public class MainHook {

    static final String OLD_TELON = "com.telon.fx", OLD_KASHIPLUS = "com.kashiplus.tweaks";
    /** En SystemUI: el centro de control lo lleva este módulo (sin KashiPlus viejo ni modo seguro). */
    static volatile boolean ccInstalled;
    private static volatile boolean sysuiChecked;
    /** Cargadores del plugin ya enganchados (el plugin puede recargarse con otro cargador). */
    private static final java.util.Map<ClassLoader, Boolean> ccDone = new java.util.WeakHashMap<>();

    private static volatile boolean launcherDone;
    /** El paquete del launcher enganchado en este proceso (com.miui.home o POCO Launcher). */
    static volatile String launcherPkg = Launchers.HYPEROS;

    /**
     * Un paquete acaba de cargarse en este proceso.
     *
     * @param pkg         paquete cargado (launcher, SystemUI o su plugin)
     * @param processName nombre del proceso; puede ser null
     * @param cl          cargador de clases del paquete: con él se buscan las clases a enganchar
     * @param dataDir     carpeta de datos del paquete (para el modo seguro del launcher)
     */
    public static void onPackage(String pkg, String processName, ClassLoader cl, String dataDir) {
        if ("com.android.systemui".equals(pkg) || "miui.systemui.plugin".equals(pkg) || Launchers.is(pkg)) {
            // Aún no hay animaciones: el hilo semilla nace con todas las CPU (ver Threads).
            try {
                Threads.init();
            } catch (Throwable t) {
                XposedBridge.log(t);
            }
        }
        // El launcher: el de HyperOS o POCO Launcher (ver Launchers), solo en su proceso principal.
        if (!Launchers.is(pkg)) return;
        if (processName != null && !processName.equals(pkg)) return;
        if (launcherDone) return;                           // una sola vez por proceso
        launcherDone = true;
        launcherPkg = pkg;
        XposedBridge.log("IceHome: " + Launchers.name(pkg) + " enganchado, motor " + engineName());
        // Modo seguro: si el launcher se está cayendo una y otra vez, arranca sin animaciones.
        final boolean allow=LauncherSafe.checkAtLoad(dataDir);
        // Los interruptores se leen cuando el launcher ya tiene su contexto: antes, con el del
        // sistema, el proveedor de ajustes rechaza la consulta y todo salía activado.
        final ClassLoader fcl = cl;
        onAttach(new WithContext() {
            @Override
            public void run(android.content.Context c) {
                LauncherSafe.started(c);
                c.registerReceiver(new android.content.BroadcastReceiver(){
                    public void onReceive(android.content.Context ctx,android.content.Intent intent){
                        LauncherSafe.reset(ctx);
                        android.os.Process.killProcess(android.os.Process.myPid());
                    }
                },new android.content.IntentFilter("dev.spider.hypermorph.RELOAD_HOME"),
                  "dev.spider.hypermorph.CONFIGURE",null,android.content.Context.RECEIVER_EXPORTED);
                c.registerReceiver(new android.content.BroadcastReceiver(){
                    public void onReceive(android.content.Context ctx,android.content.Intent i){
                        ctx.sendBroadcast(new android.content.Intent("dev.spider.hypermorph.HOME_STATUS")
                            .setPackage("dev.spider.hypermorph")
                            .putExtra("hooked",true)
                            .putExtra("safeMode",!allow)
                            .putExtra("ok",fxOk)
                            .putExtra("total",fxTotal)
                            .putExtra("failed",fxFailed.toString())
                            .putExtra("engine",engineName())
                            .putExtra("launcherPkg",launcherPkg)
                            .putExtra("recentDeck",dev.spider.hypermorph.RecentDeck.installed));
                    }
                },new android.content.IntentFilter("dev.spider.hypermorph.PING_HOME"),
                    "dev.spider.hypermorph.CONFIGURE",null,android.content.Context.RECEIVER_EXPORTED);
                if(!allow || !TuneStore.launcher(c))return;
                AutoPause.install(c,false,()->Tune.reload(c));
                c.registerReceiver(new android.content.BroadcastReceiver(){
                    public void onReceive(android.content.Context ctx,android.content.Intent i){
                        java.util.Map<String,String> m=new java.util.HashMap<>(TuneStore.current);
                        boolean enabled=i.getBooleanExtra("gaming",true);
                        m.put(AutoPause.KEY_GAME,enabled?"1":"0");
                        m.put(Exclude.KEY,enabled?i.getStringExtra("games"):"");
                        TuneStore.set(m);
                        Tune.reload(c);
                    }
                },new android.content.IntentFilter("dev.spider.hypermorph.GAMING"),
                    "dev.spider.hypermorph.CONFIGURE",null,android.content.Context.RECEIVER_EXPORTED);
                Tune.reload(c);
                installLauncher(c, fcl);
                Tune.reload(c);
            }
        });
    }

    private static void installLauncher(android.content.Context c, ClassLoader cl) {
        boolean tablet=dev.spider.hypermorph.fx.xp.XposedHelpers.findClassIfExists("com.miui.home.launcher.BaseLauncher",cl)==null;
        Tune.on(c, "icehome_genie_on");                     // primera lectura (para saber si falló)
        if (TuneStore.failed()) {
            Log.i("ajustes: la app no contestó al arrancar (¿móvil sin desbloquear?); uso la última copia guardada y vuelvo a leer al desbloquear");
        }
        Log.i("funciones: genio " + onOff(Tune.on(c, "icehome_genie_on"))
                + ", recientes " + onOff(Tune.on(c, "icehome_curtain_on"))
                + ", pila " + onOff(Tune.on(c, "icehome_stack_on"))
                + ", redimensionar carpetas " + onOff(Tune.on(c, "icehome_folder_morph_on"))
                + ", cristal carpetas " + onOff(Tune.on(c, "icehome_folder_glass_on"))
                + ", cristal iconos " + onOff(Tune.on(c, "icehome_icon_glass_on"))
                + ", menú de atajos " + onOff(Tune.on(c, "icehome_menu_on")));
        boolean resize="1".equals(TuneStore.current.get("icehome_resize_on"));
        boolean widgets="1".equals(TuneStore.current.get("icehome_widgets_on"));
        if(tablet && (resize||widgets)){
            fxTotal++;
            try{GridEditor.install(c,cl,resize,widgets);fxOk++;}
            catch(Throwable t){fxFailed.append("Grid editor ");Log.e("Grid editor",t);}
        }
        if (Tune.on(c, "icehome_genie_on")) {
            fxTotal++;
            try {
                WindowAnim.install(cl);
                Genie.installed = true;
                Genie.enabled = true;
                Genie.startThreads();
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_genie_on");
                Log.e("no se pudo instalar el genio (¿otra versión del launcher?)", t);
            }
        }
        if(!tablet && Tune.on(c,"icehome_genie_on")){
        fxTotal++;
        try {
            WallpaperZoom.install(cl);
            fxOk++;
        } catch (Throwable t) {
            fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_wallpaper_zoom");
            Log.e("no se pudo instalar el zoom del fondo", t);
        }
        }
        if(Tune.on(c,"icehome_press_on")){
        fxTotal++;
        try {
            IconPress.install(cl);
            fxOk++;
        } catch (Throwable t) {
            fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_press_on");
            Log.e("no se pudo instalar el icono que se hunde", t);
        }
        }
        try{
            dev.spider.hypermorph.RecentDeck.install(cl,"1".equals(TuneStore.current.get("recentDeck")),
                "1".equals(TuneStore.current.get("deckTop")),
                Exclude.parse(TuneStore.current.get("privateTasks")));
        }catch(Throwable t){
            String msg=t.getClass().getSimpleName()+(t.getMessage()==null?"":": "+t.getMessage());
            dev.spider.hypermorph.RecentDeck.lastError=msg;
            fxFailed.append(fxFailed.length()>0?", ":"").append("recentDeck(").append(msg).append(")");
            android.util.Log.w("HyperMorph.Recents","Using standard launcher",t);
        }
        if (Tune.on(c, "icehome_curtain_on")) {
            fxTotal++;
            try {
                RecentsCurtain.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_curtain_on");
                Log.e("no se pudo instalar la cortina de recientes", t);
            }
        }
        if (Launchers.kashiFeatures(launcherPkg) && Tune.on(c, "icehome_stack_on")) {
            fxTotal++;
            try {
                StackSwipe.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_stack_on");
                XposedBridge.log("IceHome: error instalando StackSwipe");
                XposedBridge.log(t);
            }
        }
        if (Tune.on(c, "icehome_folder_glass_on")) {
            fxTotal++;
            try {
                GlassFolder.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_folder_glass_on");
                XposedBridge.log("IceHome: error instalando GlassFolder");
                XposedBridge.log(t);
            }
        }
        // Redimensionado de carpetas como HyperOS 4 (FolderMorph). Solo el launcher de Kashi tiene
        // el tirador de redimensionar; POCO Launcher no (ver Launchers.kashiFeatures).
        if (Launchers.kashiFeatures(launcherPkg) && Tune.on(c, "icehome_folder_morph_on")) {
            fxTotal++;
            try {
                if(tablet)TabletMotion.install(cl,"folder.FolderAnimController","openFolderAnim","closeFolderAnim");else FolderMorph.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_folder_morph_on");
                Log.e("no se pudo instalar el redimensionado de carpetas (¿otra versión del launcher?)", t);
            }
        }
        if (Tune.on(c, "icehome_icon_glass_on")) {
            fxTotal++;
            try {
                IconGlass.tabletFinish=tablet;
                IconGlass.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_icon_glass_on");
                Log.e("no se pudo instalar el cristal en iconos (¿otra versión del launcher?)", t);
            }
        }
        String iconPack = TuneStore.current.get("icehome_icon_pack");
        boolean hasPack = iconPack != null && !iconPack.trim().isEmpty();
        boolean darkIcons = "1".equals(TuneStore.current.get("icehome_dark_icons_on"));
        boolean darkLive = "1".equals(TuneStore.current.get("icehome_dark_icons_live"));
        if (hasPack) {
            fxTotal++;
            try {
                boolean mask = !"0".equals(TuneStore.current.get("icehome_icon_pack_mask"));
                IconPack.install(c, cl, iconPack.trim(), darkIcons, darkLive, mask);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("iconPack");
                Log.e("Icon pack failed", t);
            }
        } else if (darkIcons) {
            fxTotal++;
            try {
                DarkIcons.install(c, cl, darkLive);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("darkIcons");
                Log.e("Dark icons failed", t);
            }
        }
        if (Tune.on(c, "icehome_dock_glass_on")) {
            fxTotal++;
            try {
                GlassDock.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_dock_glass_on");
                Log.e("no se pudo instalar el dock de cristal (¿otra versión del launcher?)", t);
            }
        }
        if (Tune.on(c, "icehome_menu_on")) {
            fxTotal++;
            try {
                if(tablet)TabletMotion.install(cl,"shortcuts.ShortcutMenu","show");else ShortcutMenuFx.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_menu_on");
                Log.e("no se pudo instalar el menú de atajos (¿otra versión del launcher?)", t);
            }
        }
        if (Tune.on(c, "icehome_drawer_on")) {
            fxTotal++;
            try {
                if(tablet)TabletMotion.install(cl,"allapps.AllAppsSheet","show");else DrawerFx.install(cl);
                fxOk++;
            } catch (Throwable t) {
                fxFailed.append(fxFailed.length() > 0 ? ", " : "").append("icehome_drawer_on");
                Log.e("no se pudo instalar el cajón estilo HyperOS 4 (¿otra versión del launcher?)", t);
            }
        }
        // Para «Compatibilidad» en la app: cuántos efectos encendidos se engancharon y cuáles no.
        XposedBridge.log("HyperMorph launcher "+fxOk+"/"+fxTotal+" "+fxFailed);
    }

    /** Efectos del launcher encendidos, los que se instalaron bien y las claves de los que fallaron. */
    private static int fxTotal, fxOk;
    private static final StringBuilder fxFailed = new StringBuilder();

    /** Para el registro: con qué API se ha cargado el módulo aquí. */
    static String engineName() {
        try {
            return XposedBridge.engine().name();
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String onOff(boolean on) {
        return on ? "sí" : "no";
    }

    interface WithContext {
        void run(android.content.Context c);
    }

    /** Ejecuta {@code w} una vez, justo después de Application.attach (ya hay contexto propio). */
    static void onAttach(final WithContext w) {
        dev.spider.hypermorph.fx.xp.XposedHelpers.findAndHookMethod(android.app.Application.class, "attach",
                android.content.Context.class, new dev.spider.hypermorph.fx.xp.XC_MethodHook() {
                    private boolean done;

                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (done) return;
                        done = true;
                        try {
                            w.run((android.content.Context) p.thisObject);
                        } catch (Throwable t) {
                            XposedBridge.log(t);
                        }
                    }
                });
    }

}
