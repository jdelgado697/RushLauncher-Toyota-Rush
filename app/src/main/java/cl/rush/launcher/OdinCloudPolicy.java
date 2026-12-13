package cl.rush.launcher;
/** Cloud must fail closed: a configured URL does not grant permission to use raw audio. */
final class OdinCloudPolicy{
    static boolean allowed(boolean enabled,boolean profile,boolean isolation,boolean foreground,boolean endpointReady){
        return enabled&&profile&&isolation&&foreground&&endpointReady;
    }
    static String blocker(boolean enabled,boolean profile,boolean isolation,boolean foreground,boolean endpointReady){
        if(!enabled)return "Activa IA protegida si quieres conversar en línea.";
        if(!profile)return "Registra y activa Voice ID.";
        if(!isolation)return "Prepara VoxLock para esta sesión.";
        if(!foreground)return "Vuelve a Rush y espera a que termine la navegación.";
        if(!endpointReady)return "Configura el servidor HTTPS de sesiones y su token.";
        return "";
    }
}