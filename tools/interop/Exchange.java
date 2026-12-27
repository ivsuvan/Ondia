package es.ivsu.ondia;
import java.io.File;
import java.nio.file.*;
import java.util.Arrays;

public final class Exchange {
    public static void main(String[] args) throws Exception {
        Path directory=Path.of(args[1]);
        for(String platform:new String[]{"mac","ios"}){
            Path source=directory.resolve(platform+".ondia");
            if(!Files.exists(source))throw new AssertionError("Falta "+source);
            RadioService phone=new RadioService(new File(args[0], "import-"+platform));
            BackupPlan plan=BackupPlan.inspect(phone,phone.store.tracks,Files.readAllBytes(source),Probe.password);
            plan.apply();
            assert phone.store.shelves.getJSONArray("fav").length()==2;
            assert phone.store.shelves.getJSONArray("lists").getJSONObject(0).getJSONArray("ids").length()==3;
            assert phone.store.queue().getJSONArray("ids").length()==3 && phone.store.position()==17298;
            assert new KeyVault(phone).read("eleven").equals("ficticia-eleven");
            assert SubsonicClient.load(phone).port.equals("8443");
            assert phone.store.address.equals("https://example.org/radio");
            System.out.println("OK · "+platform+" → Android");
            if(platform.equals("mac")) {
                byte[] exported=BackupPlan.export(phone,new BackupPlan.Snapshot(phone.store),Probe.password);
                Files.write(directory.resolve("android.ondia"),exported);
                Arrays.fill(exported,(byte)0);
            }
        }
    }
}
