# -*- coding: utf-8 -*-
"""只改布局 XML：顶部栏（品牌块+工具按钮+时钟）与紧凑底部 Tab。"""
import io

LAYOUT = "app/src/main/res/layout/activity_home.xml"
x = io.open(LAYOUT, encoding="utf-8").read()

anchor = 'android:id="@+id/homeTopBar"'
i = x.index(anchor)
block_start = x.rindex("<LinearLayout", 0, i)
block_end = x.index("</LinearLayout>", i) + len("</LinearLayout>")

NEW_BAR = '''<LinearLayout
                android:id="@+id/homeTopBar"
                android:layout_width="match_parent"
                android:layout_height="82dp"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingLeft="18dp"
                android:paddingRight="18dp">

                <TextView
                    android:id="@+id/tvBrandMark"
                    android:layout_width="38dp"
                    android:layout_height="38dp"
                    android:background="@drawable/bg_brand_mark"
                    android:gravity="center"
                    android:text="飞"
                    android:textColor="#FFFFFFFF"
                    android:textSize="18sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/tvHomeTitle"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginLeft="12dp"
                    android:text="飞牛影视"
                    android:textColor="@color/text_primary"
                    android:textSize="22sp"
                    android:textStyle="bold" />

                <View
                    android:layout_width="0dp"
                    android:layout_height="1dp"
                    android:layout_weight="1" />

                <TextView
                    android:id="@+id/btnHomeSearch"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="搜索"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/btnHomeRefresh"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:layout_marginLeft="10dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="刷新"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/btnHomeSettings"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:layout_marginLeft="10dp"
                    android:background="@drawable/bg_icon_btn"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="18dp"
                    android:paddingRight="18dp"
                    android:text="设置"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />

                <TextView
                    android:id="@+id/tvHomeClock"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginLeft="18dp"
                    android:textColor="@color/text_hint"
                    android:textSize="15sp" />
            </LinearLayout>'''

x = x[:block_start] + NEW_BAR + x[block_end:]
print("ok: top bar")

for name in ("tabMovies", "tabLibrary", "tabSettings"):
    key = 'android:id="@+id/%s"' % name
    i = x.index(key)
    seg = x[i:i + 420]
    seg = seg.replace('android:layout_width="0dp"', 'android:layout_width="wrap_content"', 1)
    seg = seg.replace('android:layout_weight="1"', 'android:minWidth="150dp"', 1)
    x = x[:i] + seg + x[i + 420:]
    print("ok:", name)

x = x.replace('''            android:layout_marginLeft="2dp"
            android:layout_marginRight="2dp"''',
              '''            android:layout_marginLeft="6dp"
            android:layout_marginRight="6dp"''')
x = x.replace('''        android:layout_height="54dp"
        android:background="@color/tab_bar_bg"''',
              '''        android:layout_height="58dp"
        android:background="@color/tab_bar_bg"''')

io.open(LAYOUT, "w", encoding="utf-8").write(x)
print("saved")
