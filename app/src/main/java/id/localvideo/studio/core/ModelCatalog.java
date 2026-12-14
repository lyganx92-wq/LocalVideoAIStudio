package id.localvideo.studio.core;

import java.util.ArrayList;
import java.util.List;

/** Daftar model bawaan. Ukuran dan SHA-256 diambil dari pointer LFS Hugging Face (Des 2026). */
public final class ModelCatalog {

    public enum Role {
        BASE("Model dasar (SD 1.5)"),
        MOTION("Modul gerak (AnimateDiff)"),
        LCM_LORA("Akselerator LCM"),
        TINY_VAE("Decoder ringan (TAESD)");

        public final String label;

        Role(String label) {
            this.label = label;
        }
    }

    public static final class Spec {
        public final String id;
        public final Role role;
        public final String title;
        public final String fileName;
        public final String url;
        /** 0 bila tidak diketahui (model tambahan pengguna). */
        public final long size;
        /** Kosong bila tidak diketahui. */
        public final String sha256;
        public final String license;
        public final String note;

        public Spec(String id, Role role, String title, String fileName, String url, long size, String sha256,
                    String license, String note) {
            this.id = id;
            this.role = role;
            this.title = title;
            this.fileName = fileName;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
            this.license = license;
            this.note = note;
        }
    }

    private static final String HF = "https://huggingface.co/";

    private ModelCatalog() {
    }

    public static List<Spec> builtIn() {
        List<Spec> list = new ArrayList<>();
        list.add(new Spec("sd15-q8", Role.BASE, "Stable Diffusion 1.5 (Q8)",
                "sd15-q8_0.gguf",
                HF + "second-state/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                1763578176L, "d0555243938c62faeefb4ac93f6c7a053ad373a4290c5256bce229aeb193bf94",
                "CreativeML OpenRAIL-M",
                "Wajib. Menentukan gaya gambar."));
        list.add(new Spec("mm-v15", Role.MOTION, "AnimateDiff v1.5 (asli 256 px)",
                "mm_sd15_v1.safetensors",
                HF + "conrevo/AnimateDiff-A1111/resolve/main/motion_module/mm_sd15_v1.safetensors",
                836054808L, "cb1858cebf3b0d83e056c7413fc9c43702f24f78c295a4cde1a8ba97f299f7df",
                "Apache-2.0 (guoyww/animatediff)",
                "Disarankan. Dilatih pada 256 px, cocok untuk HP ini."));
        list.add(new Spec("mm-animatelcm", Role.MOTION, "AnimateLCM (sedikit langkah)",
                "mm_sd15_AnimateLCM.safetensors",
                HF + "conrevo/AnimateDiff-A1111/resolve/main/motion_module/mm_sd15_AnimateLCM.safetensors",
                906505488L, "f3c5eb97c65d35362e713416e402d54174ccaa0f531f45ad80006e48199bc77d",
                "Lisensi bobot tidak dicantumkan penerbit",
                "Opsional. Dirancang untuk 4-8 langkah, dilatih pada 512 px."));
        list.add(new Spec("mm-v2", Role.MOTION, "AnimateDiff v2 (asli 384 px)",
                "mm_sd15_v2.safetensors",
                HF + "conrevo/AnimateDiff-A1111/resolve/main/motion_module/mm_sd15_v2.safetensors",
                908929664L, "d3976a7dcd11d4f5202d5360c6f1996fc669d6114c530afb3dca4769cc6dd2b2",
                "Apache-2.0 (guoyww/animatediff)",
                "Opsional. Gerak lebih baik, tetapi butuh 384 px (lebih berat)."));
        list.add(new Spec("lcm-lora", Role.LCM_LORA, "LCM-LoRA SD 1.5",
                "lcm-lora-sdv1-5.safetensors",
                HF + "latent-consistency/lcm-lora-sdv1-5/resolve/main/pytorch_lora_weights.safetensors",
                134621556L, "8f90d840e075ff588a58e22c6586e2ae9a6f7922996ee6649a7f01072333afe4",
                "OpenRAIL++-M",
                "Disarankan. Memangkas langkah dari ~20 menjadi ~8."));
        list.add(new Spec("taesd", Role.TINY_VAE, "TAESD",
                "taesd.safetensors",
                HF + "madebyollin/taesd/resolve/main/diffusion_pytorch_model.safetensors",
                9793292L, "db169d69145ec4ff064e49d99c95fa05d3eb04ee453de35824a6d0f325513549",
                "MIT",
                "Disarankan. Decode jauh lebih cepat dan hemat RAM."));
        return list;
    }

    /** Id yang dipasang oleh tombol "Unduh paket wajib". */
    public static String[] recommendedIds() {
        return new String[] {"sd15-q8", "mm-v15", "lcm-lora", "taesd"};
    }

    public static Spec find(List<Spec> list, String id) {
        for (Spec s : list) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }
}
