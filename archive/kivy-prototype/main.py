# Archived original Kivy UI prototype. The active Android app now lives under app/.

from kivy.app import App
from kivy.core.window import Window
from kivy.metrics import dp
from kivy.uix.boxlayout import BoxLayout
from kivy.uix.button import Button
from kivy.uix.label import Label
from kivy.uix.slider import Slider
from kivy.uix.widget import Widget
from kivy.graphics import Color, RoundedRectangle

BG = (0.035, 0.047, 0.075, 1)
PANEL = (0.075, 0.09, 0.13, 1)
ACCENT = (0.30, 0.72, 0.98, 1)
MUTED = (0.58, 0.65, 0.75, 1)
WHITE = (0.92, 0.95, 0.99, 1)


class Surface(BoxLayout):
    def __init__(self, **kwargs):
        super().__init__(**kwargs)
        self.orientation = "vertical"
        self.padding = dp(16)
        self.spacing = dp(12)
        with self.canvas.before:
            Color(*PANEL)
            self.bg = RoundedRectangle(radius=[dp(18)])
        self.bind(pos=self._sync, size=self._sync)

    def _sync(self, *_):
        self.bg.pos = self.pos
        self.bg.size = self.size


class KyronFlowApp(App):
    def build(self):
        self.title = "KYRON FLOW"
        Window.clearcolor = BG

        root = BoxLayout(
            orientation="vertical",
            padding=[dp(18), dp(18), dp(18), dp(14)],
            spacing=dp(14),
        )

        header = BoxLayout(orientation="vertical", size_hint_y=None, height=dp(66))
        brand = Label(
            text="[b]KYRON[/b] [color=5ABEFF]FLOW[/color]",
            markup=True, font_size="25sp", halign="left",
            color=WHITE, size_hint_y=None, height=dp(34),
        )
        brand.bind(size=lambda obj, value: setattr(obj, "text_size", value))
        subtitle = Label(
            text="VIDEO MOTION STUDIO  •  EARLY BUILD",
            font_size="10sp", color=MUTED, halign="left",
            size_hint_y=None, height=dp(22),
        )
        subtitle.bind(size=lambda obj, value: setattr(obj, "text_size", value))
        header.add_widget(brand)
        header.add_widget(subtitle)
        root.add_widget(header)

        preview = Surface(size_hint_y=0.48, padding=dp(14))
        preview.add_widget(Widget())
        preview_label = Label(
            text="[color=5ABEFF]▣[/color]\n[b]No video selected[/b]\n[color=94A6BD]Import a clip to start editing[/color]",
            markup=True, halign="center", valign="middle", font_size="15sp",
        )
        preview_label.bind(size=lambda obj, value: setattr(obj, "text_size", value))
        preview.add_widget(preview_label)
        preview.add_widget(Widget())
        root.add_widget(preview)

        import_btn = Button(
            text="＋   IMPORT VIDEO", size_hint_y=None, height=dp(52),
            background_normal="", background_color=ACCENT,
            color=(0.02, 0.05, 0.08, 1), bold=True, font_size="14sp",
        )
        import_btn.bind(on_release=self.not_ready)
        root.add_widget(import_btn)

        settings = Surface(size_hint_y=None, height=dp(196))
        settings.add_widget(Label(
            text="[b]MOTION SETTINGS[/b]", markup=True, color=WHITE,
            halign="left", size_hint_y=None, height=dp(26), font_size="13sp",
        ))
        settings.add_widget(self.setting_row("Frame multiplier", "2×"))
        settings.add_widget(self.setting_row("Motion blur", "Off"))
        settings.add_widget(Label(
            text="[color=94A6BD]Processing controls will unlock as features are added.[/color]",
            markup=True, font_size="10sp", halign="left",
            size_hint_y=None, height=dp(22),
        ))
        root.add_widget(settings)

        export_btn = Button(
            text="EXPORT VIDEO  →", size_hint_y=None, height=dp(50),
            background_normal="", background_color=(0.12, 0.17, 0.24, 1),
            color=MUTED, bold=True, font_size="13sp",
        )
        export_btn.bind(on_release=self.not_ready)
        root.add_widget(export_btn)

        footer = Label(
            text="KYRON FLOW  •  BUILD 0.1.0  •  PREVIEW UI",
            color=(0.38, 0.46, 0.57, 1), font_size="9sp",
            size_hint_y=None, height=dp(18),
        )
        root.add_widget(footer)
        return root

    def setting_row(self, title, value):
        row = BoxLayout(size_hint_y=None, height=dp(32))
        label = Label(text=title, color=MUTED, halign="left", font_size="12sp")
        label.bind(size=lambda obj, size: setattr(obj, "text_size", size))
        value_label = Label(text=value, color=ACCENT, halign="right", font_size="12sp")
        row.add_widget(label)
        row.add_widget(value_label)
        return row

    def not_ready(self, *_):
        # Import and export will be connected in later development steps.
        pass


if __name__ == "__main__":
    KyronFlowApp().run()
