# -*- coding: utf-8 -*-
"""一次性生成 Netflix 风格 drawable 资源。"""
import io
import os

BASE = os.path.join("app", "src", "main", "res", "drawable")

FILES = {}

FILES["bg_app_gradient.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 纯黑画布：海报才是主角，不做任何渐变 -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/bg_dark" />
</shape>
"""

FILES["bg_media_card.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 海报卡不再有底框和描边 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/transparent" />
        </shape>
    </item>
</selector>
"""

FILES["bg_card_focus_ring.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/transparent" />
    <corners android:radius="7dp" />
    <stroke android:width="2.5dp" android:color="#FFFFFFFF" />
</shape>
"""

FILES["bg_header_row.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#0DFFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/transparent" />
        </shape>
    </item>
</selector>
"""

FILES["selector_tab.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 底部导航：不用彩色胶囊，聚焦时只浮一层极淡白 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#1FFFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/transparent" />
        </shape>
    </item>
</selector>
"""

FILES["bg_poster_scrim.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 海报底部遮罩：保证片名在任何海报上都读得清 -->
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <gradient
        android:angle="270"
        android:centerColor="#00000000"
        android:endColor="@color/poster_scrim"
        android:startColor="#00000000"
        android:type="linear" />
</shape>
"""

FILES["bg_hero_scrim.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 主视觉压暗：底部融进纯黑，左侧压暗，保证压在上面的文字永远清晰 -->
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item>
        <shape android:shape="rectangle">
            <gradient
                android:angle="270"
                android:centerColor="#66000000"
                android:centerY="0.55"
                android:endColor="@color/scrim_strong"
                android:startColor="#00000000"
                android:type="linear" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <gradient
                android:angle="0"
                android:centerColor="#33000000"
                android:endColor="#B3000000"
                android:startColor="#00000000"
                android:type="linear" />
        </shape>
    </item>
</layer-list>
"""

FILES["btn_hero_primary.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 主视觉主按钮：白色实心播放键 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#FFEDEDED" />
            <corners android:radius="4dp" />
            <stroke android:width="2dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
</selector>
"""

FILES["btn_hero_secondary.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 主视觉次按钮：半透明磨砂 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#80FFFFFF" />
            <corners android:radius="4dp" />
            <stroke android:width="2dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/overlay_glass" />
            <corners android:radius="4dp" />
        </shape>
    </item>
</selector>
"""

FILES["bg_card.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/bg_card" />
    <corners android:radius="6dp" />
    <stroke android:width="1dp" android:color="#FF1C1C1C" />
</shape>
"""

FILES["bg_row_focus.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 设置页行：常态透明，聚焦时浮一层极淡的白 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#1FFFFFFF" />
            <corners android:radius="4dp" />
            <stroke android:width="1.5dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#14FFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/transparent" />
            <corners android:radius="4dp" />
        </shape>
    </item>
</selector>
"""

FILES["bg_chip.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<!-- 顶部导航文字：常态全透明，聚焦时极淡浮层 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#1FFFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/transparent" />
        </shape>
    </item>
</selector>
"""

FILES["bg_action_chip.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFFFF" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#14FFFFFF" />
            <corners android:radius="4dp" />
            <stroke android:width="1dp" android:color="#40FFFFFF" />
        </shape>
    </item>
</selector>
"""

FILES["bg_btn_primary.xml"] = """<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <shape android:shape="rectangle">
            <solid android:color="@color/bg_button_focused" />
            <corners android:radius="4dp" />
            <stroke android:width="2dp" android:color="#FFFFFFFF" />
        </shape>
    </item>
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="@color/bg_button_pressed" />
            <corners android:radius="4dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/bg_button_normal" />
            <corners android:radius="4dp" />
        </shape>
    </item>
</selector>
"""

for name, body in FILES.items():
    with io.open(os.path.join(BASE, name), "w", encoding="utf-8") as f:
        f.write(body)

print("written %d drawables" % len(FILES))
