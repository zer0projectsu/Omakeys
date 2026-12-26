package nl.omarchy.keyboard;

/** 23 ingebouwde kleurthema's. Velden: background, lighter_background
 *  (toets), muted (border), bright_foreground (tekst), accent, green, red.
 *  Herkomst en licentie: zie NOTICES.md in het GitHub-pakket. */
final class Themes {
    static final class Theme {
        final String id, title;
        final int bg, key, border, text, accent, green, red;
        Theme(String id,String title,int bg,int key,int border,int text,int accent,int green,int red){
            this.id=id;this.title=title;this.bg=bg;this.key=key;this.border=border;
            this.text=text;this.accent=accent;this.green=green;this.red=red;}
    }
    static final Theme[] ALL = {
        new Theme("catppuccin-latte","Catppuccin Latte",0xFFEFF1F5,0xFFDCE0E8,0xFFACB0BE,0xFF4C4F69,0xFF1E66F5,0xFF40A02B,0xFFD20F39),
        new Theme("catppuccin","Catppuccin",0xFF1E1E2E,0xFF313244,0xFF585B70,0xFFCDD6F4,0xFF89B4FA,0xFFA6E3A1,0xFFF38BA8),
        new Theme("ethereal","Ethereal",0xFF060B1E,0xFF131A3A,0xFF6D7DB6,0xFFFFCEAD,0xFF7D82D9,0xFF92A593,0xFFED5B5A),
        new Theme("everforest","Everforest",0xFF2D353B,0xFF343F44,0xFF475258,0xFFD3C6AA,0xFF7FBBB3,0xFFA7C080,0xFFE67E80),
        new Theme("flexoki-light","Flexoki Light",0xFFFFFCF0,0xFFE6E4D9,0xFFB7B5AC,0xFF100F0F,0xFF205EA6,0xFF879A39,0xFFD14D41),
        new Theme("gruvbox","Gruvbox",0xFF282828,0xFF3C3836,0xFF665C54,0xFFD4BE98,0xFF7DAEA3,0xFFA9B665,0xFFEA6962),
        new Theme("hackerman","Hackerman",0xFF0B0C16,0xFF151828,0xFF2D3450,0xFFDDF7FF,0xFF82FB9C,0xFF4FE88F,0xFF50F872),
        new Theme("jade-horse","Jade Horse",0xFF142620,0xFF203B31,0xFF64887B,0xFFF0FAF4,0xFF8BCBB1,0xFF8BCBB1,0xFFD88D91),
        new Theme("kanagawa","Kanagawa",0xFF1F1F28,0xFF223249,0xFF54546D,0xFFDCD7BA,0xFFDCD7BA,0xFF76946A,0xFFC34043),
        new Theme("last-horizon","Last Horizon",0xFF0C0B0C,0xFF0C0B0C,0xFF584E51,0xFFE2DDDC,0xFFB59790,0xFF87A9B0,0xFFC38B7B),
        new Theme("lumon","Lumon",0xFF16242D,0xFF1B2D40,0xFF304860,0xFFF2FCFF,0xFF8BC9EB,0xFF5E95BC,0xFF4D86B0),
        new Theme("lupine","Lupine",0xFFFAFAFA,0xFFF5F5F5,0xFF9E9E9E,0xFF000000,0xFF3264EB,0xFF4A2FD0,0xFFC900C4),
        new Theme("matte-black","Matte Black",0xFF121212,0xFF1E1E1E,0xFF333333,0xFFBEBEBE,0xFFE68E0D,0xFFFFC107,0xFFD35F5F),
        new Theme("miasma","Miasma",0xFF222222,0xFF2C2C2C,0xFF666666,0xFFC2C2B0,0xFF78824B,0xFF5F875F,0xFF685742),
        new Theme("nord","Nord",0xFF2E3440,0xFF3B4252,0xFF4C566A,0xFFD8DEE9,0xFF81A1C1,0xFFA3BE8C,0xFFBF616A),
        new Theme("retro-82","Retro 82",0xFF05182E,0xFF0A2540,0xFF2A6B78,0xFFF6DCAC,0xFFFAA968,0xFF028391,0xFFF85525),
        new Theme("ristretto","Ristretto",0xFF2C2525,0xFF3D2F2A,0xFF72696A,0xFFE6D9DB,0xFFF38D70,0xFFADDA78,0xFFFD6883),
        new Theme("rose-pine","Rose Pine",0xFFFAF4ED,0xFFF2E9E1,0xFFCECACD,0xFF575279,0xFF56949F,0xFF286983,0xFFB4637A),
        new Theme("solitude","Solitude",0xFF101315,0xFF101315,0xFF4B4E55,0xFFA5AEB4,0xFF798186,0xFF9FA5A9,0xFF565D60),
        new Theme("starship","Starship",0xFF1C1C1E,0xFF2C2C2E,0xFF8E8E93,0xFFFFFFFF,0xFFFF9F0A,0xFFFF9F0A,0xFFFF5F4A),
        new Theme("tokyo-night","Tokyo Night",0xFF1A1B26,0xFF24283B,0xFF414868,0xFFC0CAF5,0xFF7AA2F7,0xFF9ECE6A,0xFFF7768E),
        new Theme("vantablack","Vantablack",0xFF000000,0xFF1A1A1A,0xFF7A7A7A,0xFFFFFFFF,0xFF8D8D8D,0xFFB6B6B6,0xFFA4A4A4),
        new Theme("white","White",0xFFFFFFFF,0xFFC0C0C0,0xFF808080,0xFF000000,0xFF6E6E6E,0xFF3A3A3A,0xFF2A2A2A),
    };
    static Theme byId(String id){
        if (id != null) for(Theme t:ALL) if(t.id.equals(id)) return t;
        for(Theme t:ALL) if(t.id.equals("tokyo-night")) return t;
        return ALL[0];
    }
}
