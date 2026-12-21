package com.salep.editor;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.UUID;

final class LibraryScreen extends Ui {
    private final MainActivity host;

    LibraryScreen(MainActivity activity) {
        super(activity);
        host = activity;
    }

    View create(List<Project> projects) {
        LinearLayout page = column();
        page.setPadding(dp(20), dp(10), dp(20), dp(20));
        LinearLayout header = add(page, row(), MATCH, 64);
        ImageView mark = new ImageView(context);
        mark.setImageResource(R.drawable.mark);
        add(header, mark, 31, 31);
        space(header, 10);
        TextView name = weight(header, label("Salep", 27, TEXT, true), MATCH);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setLetterSpacing(-.04f);
        add(header, icon(R.drawable.ic_help, "Yardım", MUTED, this::help), 46, 46);
        ScrollView scroll = weight(page, new ScrollView(context), MATCH);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout list = add(scroll, column(), MATCH, WRAP);
        if (projects.isEmpty()) {
            list.setGravity(Gravity.CENTER_VERTICAL);
            example(list);
        } else {
            space(list, 14);
            LinearLayout section = add(list, row(), MATCH, 56);
            weight(section, label("Projelerim", 21, TEXT, true), MATCH);
            add(section, label(String.valueOf(projects.size()), 15, MUTED, true), WRAP, MATCH);
            for (Project p : projects) {
                LinearLayout item = add(list, row(), MATCH, 96);
                tap(item, Color.TRANSPARENT, 12, () -> host.open(p, false));
                add(item, cover(p.clips.get(0)), 100, 67);
                space(item, 14);
                LinearLayout text = weight(item, column(), WRAP);
                add(text, label(p.name, 17, TEXT, true), MATCH, 26);
                add(text, label(subtitle(p), 13, MUTED, false), MATCH, 22);
                add(item, icon(R.drawable.ic_more, "Proje seçenekleri", MUTED, () -> options(p)), 44, 48);
                line(list);
            }
            space(list, 12);
            TextView sample = button("Örnek projeyi aç", Color.TRANSPARENT, MUTED,
                    () -> host.open(exampleProject(), true));
            add(list, sample, MATCH, 48);
        }
        space(page, 16);
        LinearLayout start = add(page, row(), MATCH, 58);
        start.setGravity(Gravity.CENTER);
        tap(start, ACCENT, 15, () -> host.pick(MainActivity.NEW));
        add(start, image(R.drawable.ic_plus, INK), 24, 24);
        space(start, 9);
        add(start, label("Yeni proje", 17, INK, true), WRAP, MATCH);
        return page;
    }

    private String subtitle(Project p) {
        return p.clips.size() + " klip   ·   " + time(p.duration());
    }

    private ImageView cover(Project.Clip clip) {
        ImageView view = host.thumbnails.cover(context, clip, 300);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setBackground(solid(CONTROL, 10));
        view.setClipToOutline(true);
        return view;
    }

    private void example(LinearLayout list) {
        Project example = exampleProject();
        TextView lead = label("Örnek proje", 15, MUTED, true);
        add(list, lead, MATCH, 42);
        LinearLayout card = add(list, column(), MATCH, WRAP);
        tap(card, PANEL, 18, () -> host.open(example, true));
        card.setClipToOutline(true);
        int width = Math.min(context.getResources().getDisplayMetrics().widthPixels, dp(540)) - dp(40);
        // First launch needs no video decoder. The poster is a small still from the demo.
        ImageView poster = add(card, new ImageView(context), MATCH, Math.round(width * 9 / (16 * density)));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setImageResource(R.drawable.orbit_cover);
        LinearLayout info = add(card, row(), MATCH, 82);
        pad(info, 17, 0);
        LinearLayout words = weight(info, column(), WRAP);
        add(words, label(example.name, 19, TEXT, true), MATCH, 29);
        add(words, label(subtitle(example), 14, MUTED, false), MATCH, 22);
        ImageView arrow = add(info, image(R.drawable.ic_arrow, TEXT), 40, 40);
        arrow.setBackground(solid(CONTROL, 20));
        pad(arrow, 9, 9);
        space(list, 12);
        add(list, body("Düzenlemeyi denemek için bu projeyi açabilir veya kendi videolarınla başlayabilirsin."), MATCH, WRAP);
        space(list, 28);
    }

    Project exampleProject() {
        Project p = new Project();
        p.name = "Yörünge";
        String[] titles = {"Kuzey ışıkları", "Şehir ışıkları", "Güney ışıkları"};
        String rawName = context.getResources().getResourceEntryName(R.raw.orbit);
        String res = "android.resource://" + context.getPackageName();
        String uri = res + "/raw/" + rawName;
        for (int i = 0; i < 3; i++) {
            Project.Clip clip = new Project.Clip();
            clip.name = titles[i];
            clip.uri = uri;
            clip.duration = 9000;
            clip.in = i * 3000L;
            clip.out = clip.in + 3000;
            clip.fps = 24;
            clip.width = 768;
            clip.height = 432;
            if (i > 0) clip.entry = 500;
            if (i == 0) clip.endZoom = 110;
            p.clips.add(clip);
        }
        p.addLayer(p.clips.get(1));
        Project.Layer inset = p.layers.get(0);
        inset.clip.out = inset.clip.in + 2650;
        inset.size = 35;
        p.addText(titles[0]);
        Project.Layer title = p.layers.get(1);
        title.y = 87;
        title.box = false;
        p.resizeStill(title, 2500);

        Project.Clip photo = new Project.Clip();
        photo.uri = res + "/drawable/orbit_cover";
        photo.name = "Kutup ışıkları";
        photo.width = 768;
        photo.height = 432;
        photo.duration = photo.out = 3300;
        p.cursor = 3200;
        p.addLayer(photo, Project.PHOTO);

        Project.Clip sound = new Project.Clip();
        sound.name = "Yörünge";
        sound.uri = res + "/raw/" + context.getResources().getResourceEntryName(R.raw.yorunge);
        sound.hasAudio = true;
        sound.volume = 70;
        sound.duration = sound.out = 8000;
        p.cursor = 500;
        p.addLayer(sound, Project.SOUND);
        p.cursor = 0;
        return p;
    }

    private void options(Project p) {
        Sheet menu = new Sheet(p.name);
        menu.option(R.drawable.ic_rename, "Yeniden adlandır", TEXT, () ->
                host.input("Proje adı", p.name, 48, false, value -> {
                    p.name = value;
                    host.drafts.save(p);
                    host.library();
                }));
        menu.option(R.drawable.ic_copy, "Projeyi çoğalt", TEXT, () -> {
            Project copy = p.copy();
            copy.id = UUID.randomUUID().toString();
            copy.name = p.name + " (kopya)";
            host.drafts.save(copy);
            host.library();
        });
        menu.option(R.drawable.ic_trash, "Taslağı sil", RED, () -> {
            Sheet confirm = new Sheet("Taslak silinsin mi?");
            add(confirm.content, body("“" + p.name + "” projesindeki düzenlemeler silinecek. Kaynak videolar ve dışa aktardığın dosyalar korunacak."), MATCH, WRAP);
            space(confirm.content, 15);
            confirm.option(R.drawable.ic_trash, "Taslağı sil", RED, () -> {
                host.drafts.delete(p);
                host.library();
            });
            confirm.option(R.drawable.ic_close, "Vazgeç", TEXT, () -> {});
            confirm.show();
        });
        menu.show();
    }

    private void help() {
        Sheet s = new Sheet("Salep");
        add(s.content, body("Yeni proje ile bir veya daha fazla video seç. Zaman çizelgesinde düzenlemek istediğin klibe dokun. İki parmakla yakınlaştırabilir, oklarla kare kare ilerleyebilirsin."), MATCH, WRAP);
        space(s.content, 14);
        add(s.content, body("Katman ile video, görsel, metin veya ses ekle. Seçtiğin aralık doluysa yeni bir satır açılır. Satırlar arasında dikey kaydır. Bir şeridi yatay sürükleyerek başlangıcını, Süre veya Kırp ile uzunluğunu ayarla. Ana video projenin süresini belirler."), MATCH, WRAP);
        space(s.content, 14);
        add(s.content, body("Görseli veya yazıyı önizlemede sürükle, iki parmakla boyutlandır. Ses satırında düzeyi ve sesin açılıp kısılma süresini seç. Kadraj içinde Hareket ile klibin başı ve sonu için farklı kadrajlar seç."), MATCH, WRAP);
        space(s.content, 18);
        add(s.content, label("Taslaklar", 17, TEXT, true), MATCH, 36);
        add(s.content, body("Değişiklikler bu cihazda kaydedilir. Düzenlemeye devam etmek için kaynak dosyaları taşıma veya silme. Uygulamayı kaldırmak taslakları da siler."), MATCH, WRAP);
        space(s.content, 18);
        add(s.content, label("Örnek görüntüler", 17, TEXT, true), MATCH, 36);
        add(s.content, body("NASA, Johnson Space Center, Earth Science and Remote Sensing Unit. Uluslararası Uzay İstasyonu’ndan çekilen üç kısa zaman atlamalı görüntü."), MATCH, WRAP);
        space(s.content, 20);
        add(s.content, button("Tamam", CONTROL, TEXT, s::dismiss), MATCH, 48);
        s.show();
    }
}
