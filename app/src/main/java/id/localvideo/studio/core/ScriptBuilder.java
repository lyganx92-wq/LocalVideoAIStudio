package id.localvideo.studio.core;

import java.util.Locale;

/**
 * Menyusun skrip pipeline Image-to-Video (bahasa DGL milik stable-diffusion.cpp).
 *
 * <p>Alur: foto (atau foto yang sudah digeser per frame untuk gerakan kamera) → encode VAE →
 * tambah noise sesuai intensitas gerak → sampling UNet SD 1.5 + modul gerak AnimateDiff →
 * decode per frame. Prompt tidak disisipkan ke dalam skrip; keduanya dikirim sebagai input
 * string sehingga karakter apa pun aman.</p>
 */
public final class ScriptBuilder {

    public static final class Models {
        public final String base;
        public final String motion;
        /** Boleh null bila LCM tidak dipakai. */
        public final String lcmLora;
        /** Boleh null bila VAE penuh dipakai. */
        public final String tinyVae;

        public Models(String base, String motion, String lcmLora, String tinyVae) {
            this.base = base;
            this.motion = motion;
            this.lcmLora = lcmLora;
            this.tinyVae = tinyVae;
        }
    }

    private ScriptBuilder() {
    }

    /** Jumlah gambar yang harus dikirim ke mesin: satu, atau satu per frame bila kamera bergerak. */
    public static int inputImageCount(GenParams p) {
        return "none".equals(p.camera) || p.cameraAmount <= 0f ? 1 : p.frames;
    }

    public static String[] inputNames(GenParams p) {
        String[] names = new String[inputImageCount(p)];
        for (int i = 0; i < names.length; i++) names[i] = "f" + i;
        return names;
    }

    public static String[] outputNames(GenParams p) {
        String[] names = new String[p.frames];
        for (int i = 0; i < names.length; i++) names[i] = "v" + i;
        return names;
    }

    public static String build(GenParams p, Models m) {
        String error = p.validate();
        if (error != null) throw new IllegalArgumentException(error);
        if (p.seed < 0) throw new IllegalArgumentException("Seed harus sudah ditentukan.");
        if (p.useLcmLora && m.lcmLora == null) throw new IllegalArgumentException("Model LCM-LoRA belum dipilih.");
        if (p.tinyVae && m.tinyVae == null) throw new IllegalArgumentException("Model TAESD belum dipilih.");

        String residency = p.lowMemory ? ", params_backend = \"disk\"" : "";
        String[] images = inputNames(p);
        StringBuilder s = new StringBuilder(4096);
        s.append("# version: 0.0.0\n");
        s.append("fn encode_frame(vae, pixels) {\n");
        s.append("    rng = make_rng(\"cuda\", seed = 1)\n");
        s.append("    encoded = vae_encode(vae, image::to_f32(pixels), rng = rng, posterior = \"mode\")\n");
        s.append("    return vae_to_unet_latents(vae, encoded)\n");
        s.append("}\n\n");

        s.append("fn main(");
        for (String name : images) s.append(name).append(", ");
        s.append("prompt, negative) {\n");

        line(s, "base_unet = load_unet(" + quote(m.base) + ", family = \"sd1\"" + residency + ")");
        String spatial = "base_unet";
        if (p.useLcmLora) {
            line(s, "lora = load_lora(" + quote(m.lcmLora) + ")");
            line(s, "spatial = apply_lora(base_unet, lora, weight = " + num(p.loraWeight) + ", mode = \"forward\")");
            spatial = "spatial";
        }
        line(s, "motion = animatediff::load(" + quote(m.motion) + ", family = \"sd1\"" + residency + ")");
        line(s, "unet = animatediff::apply(" + spatial + ", motion)");
        line(s, "text = load_text_encoder(" + quote(m.base) + ", family = \"sd1\"" + residency + ")");
        if (p.tinyVae) {
            line(s, "vae = load_tae(" + quote(m.tinyVae) + ", family = \"sd1\"" + residency + ")");
        } else {
            line(s, "vae = load_vae(" + quote(m.base) + ", family = \"sd1\"" + residency + ")");
        }

        for (int i = 0; i < images.length; i++) {
            line(s, "l" + i + " = encode_frame(vae, " + images[i] + ")");
        }
        String shape = "latent_shape(vae, width = " + p.width + ", height = " + p.height + ", batch = " + p.frames + ")";
        if (images.length == 1) {
            line(s, "base = tensor::broadcast_to(l0, " + shape + ")");
        } else {
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < images.length; i++) {
                if (i > 0) list.append(", ");
                list.append('l').append(i);
            }
            line(s, "base = tensor::concat([" + list + "], axis = 3)");
        }

        line(s, "rng = make_rng(\"cuda\", seed = " + p.seed + ")");
        String size = ", width = " + p.width + ", height = " + p.height;
        line(s, "pos = predictor(unet, encode_prompt(text, prompt" + size + "), prediction = \"eps\")");
        if (p.cfg > 1.0f) {
            line(s, "neg = predictor(unet, encode_prompt(text, negative" + size + "), prediction = \"eps\")");
            line(s, "guided = cfg(pos, neg, scale = " + num(p.cfg) + ")");
        } else {
            line(s, "guided = pos");
        }
        line(s, "full_sigmas = make_sigmas(guided, latent = base, scheduler = " + quote(p.scheduler)
                + ", steps = " + p.steps + ")");
        line(s, "sigmas = full_sigmas[" + (p.steps - p.retainedSteps()) + ":]");
        line(s, "noise = tensor::randn_like(base, rng = rng)");
        line(s, "start = add_noise(guided, base, noise, sigma = sigmas[0])");

        String maskArgs = "";
        float[] weights = FrameMask.weights(p.anchor, p.frames);
        if (weights != null) {
            StringBuilder values = new StringBuilder();
            for (int i = 0; i < weights.length; i++) {
                if (i > 0) values.append(", ");
                values.append(num(weights[i]));
            }
            line(s, "weights = tensor::vector([" + values + "])");
            line(s, "mask = tensor::broadcast_to(tensor::reshape(weights, [1, 1, 1, " + p.frames
                    + "]), tensor::shape(base))");
            maskArgs = ", base = base, denoise_mask = mask";
        }
        line(s, "latent = sample(start, sigmas, predict = guided, method = " + quote(p.sampler)
                + ", rng = rng" + maskArgs + ")");

        for (int i = 0; i < p.frames; i++) {
            line(s, "v" + i + " = vae_decode(vae, unet_to_vae_latents(vae, latent[:, :, :, " + i + ":" + (i + 1) + "]))");
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < p.frames; i++) {
            if (i > 0) result.append(", ");
            result.append('v').append(i).append(" = v").append(i);
        }
        line(s, "return {" + result + "}");
        s.append("}\n");
        return s.toString();
    }

    private static void line(StringBuilder s, String text) {
        s.append("    ").append(text).append('\n');
    }

    static String num(float value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    /** String literal dengan escape gaya JSON, sesuai aturan DGL. */
    static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        out.append('"');
        return out.toString();
    }
}
