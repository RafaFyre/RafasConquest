#version 150

// A poster figure lit from Veil's layers (its flat colour and which way each face points, x right, y up, z to the lens):
// a warm key light, a weak fill in the faction's colour, and a cold rim from behind on the far side, on the faces that
// turn to it and as a thin line along the outline.

uniform sampler2D Albedo;
uniform sampler2D Normal;
uniform vec3 KeyDir;
uniform vec3 FillColour;

in vec2 texCoord;

out vec4 fragColor;

const vec3 AMBIENT = vec3(0.10, 0.11, 0.14);
const vec3 KEY_COLOUR = vec3(1.15, 0.86, 0.60);
const vec3 RIM_DIR = vec3(0.8, 0.3, -0.5);
const vec3 RIM_COLOUR = vec3(0.65, 0.82, 1.15);
const vec3 FILL_DIR = vec3(0.6, -0.2, 0.75);

void main() {
    vec4 albedo = texture(Albedo, texCoord);
    if (albedo.a < 0.1) {
        fragColor = vec4(0.0);
        return;
    }
    vec3 n = normalize(texture(Normal, texCoord).xyz);
    float key = max(dot(n, normalize(KeyDir)), 0.0);
    float fill = max(dot(n, normalize(FILL_DIR)), 0.0);
    float rimFace = max(dot(n, normalize(RIM_DIR)), 0.0);

    // The outline on the rim's side: empty picture just past this texel, toward the rim light.
    vec2 texel = 1.0 / vec2(textureSize(Albedo, 0));
    vec2 toRim = normalize(RIM_DIR.xy);
    float edge = 0.0;
    for (int i = 1; i <= 3; i++) {
        float empty = 1.0 - texture(Albedo, texCoord + toRim * texel * float(i)).a;
        edge = max(edge, empty * (1.0 - float(i - 1) / 3.0));
    }

    vec3 c = albedo.rgb * (AMBIENT + KEY_COLOUR * key + FillColour * fill + RIM_COLOUR * rimFace * 0.9)
            + RIM_COLOUR * edge * 0.45;
    c = c / (1.0 + 0.25 * c) * 1.25; // a soft shoulder, so the key never clips flat
    fragColor = vec4(c, albedo.a);
}
