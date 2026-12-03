# -*- coding: utf-8 -*-
"""把首页布局改成 Netflix 式的极简结构：纯黑、文字导航、去掉外观入口、内容边到边。"""
import io

P = "app/src/main/res/layout/activity_home.xml"
s = io.open(P, encoding="utf-8").read()

def rep(old, new, note):
    global s
    assert old in s, "NOT FOUND: " + note
    s = s.replace(old, new, 1)
    print("ok:", note)

rep('android:background="@drawable/bg_app_gradient"',
    'android:background="@color/bg_dark"', "root bg")

rep("""                android:id="@+id/homeTopBar"
                android:layout_width="match_parent"
                android:layout_height="62dp"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingLeft="20dp"
                android:paddingRight="20dp">""",
    """                android:id="@+id/homeTopBar"
                android:layout_width="match_parent"
                android:layout_height="56dp"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingLeft="22dp"
                android:paddingRight="22dp">""", "top bar")

rep("""                    android:text="飞牛影视"
                    android:textColor="@color/text_primary"
                    android:textSize="23sp"
                    android:textStyle="bold" />""",
    """                    android:letterSpacing="0.04"
                    android:text="飞牛影视"
                    android:textColor="@color/text_primary"
                    android:textSize="19sp"
                    android:textStyle="bold" />""", "title")

rep("""                <TextView
                    android:id="@+id/btnHomeSearch"
                    android:layout_width="wrap_content"
                    android:layout_height="40dp"
                    android:layout_marginRight="10dp"
                    android:background="@drawable/bg_chip"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingLeft="16dp"
                    android:paddingRight="16dp"
                    android:text="🔍 搜索"
                    android:textColor="@color/text_primary"
                    android:textSize="14sp" />""",
    """                <TextView
                    android:id="@+id/btnHomeSearch"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:background="@drawable/bg_chip"
                    android:focusable="true"
                    android:gravity="center"
                    android:letterSpacing="0.06"
                    android:paddingLeft="14dp"
                    android:paddingRight="14dp"
                    android:text="搜索"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp" />""", "search")

rep("""                android:id="@+id/libTabScroll"
                android:layout_width="match_parent"
                android:layout_height="50dp""",
    """                android:id="@+id/libTabScroll"
                android:layout_width="match_parent"
                android:layout_height="44dp""", "nav row height")

rep("""                    android:id="@+id/libTabRow"
                    android:layout_width="wrap_content"
                    android:layout_height="match_parent"
                    android:gravity="center_vertical"
                    android:orientation="horizontal"
                    android:paddingLeft="16dp"
                    android:paddingRight="16dp" />""",
    """                    android:id="@+id/libTabRow"
                    android:layout_width="wrap_content"
                    android:layout_height="match_parent"
                    android:gravity="center_vertical"
                    android:orientation="horizontal"
                    android:paddingLeft="12dp"
                    android:paddingRight="22dp" />""", "nav row padding")

rep("""                    android:id="@+id/moviesGridContainer"
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical"
                    android:padding="8dp">""",
    """                    android:id="@+id/moviesGridContainer"
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical">""", "content edge to edge")

# 删除「外观」设置行
theme_block = """                        <!-- 外观（白天/夜间） -->
                        <RelativeLayout
                            android:id="@+id/rlThemeSetting"
                            android:layout_width="match_parent"
                            android:layout_height="52dp"
                            android:layout_marginTop="8dp"
                            android:background="@drawable/bg_row_focus"
                            android:focusable="true"
                            android:paddingLeft="12dp"
                            android:paddingRight="12dp">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:layout_centerVertical="true"
                                android:text="外观"
                                android:textColor="@color/text_primary"
                                android:textSize="14sp" />

                            <TextView
                                android:id="@+id/tvThemeValue"
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:layout_alignParentRight="true"
                                android:layout_centerVertical="true"
                                android:text="跟随系统"
                                android:textColor="@color/colorAccent"
                                android:textSize="14sp" />

                        </RelativeLayout>

"""
rep(theme_block, "", "remove appearance row")

# 去掉 Tab 栏上方的分割线
rep("""    <View
        android:layout_width="match_parent"
        android:layout_height="1dp"
        android:background="@color/divider" />

    <!-- ========== 底部 Tab 栏 ========== -->""",
    """    <!-- ========== 底部 Tab 栏 ========== -->""", "remove tab divider")

rep("""        android:id="@+id/tabBar"
        android:layout_width="match_parent"
        android:layout_height="58dp"
        android:background="@color/tab_bar_bg"
        android:gravity="center"
        android:orientation="horizontal"
        android:paddingLeft="6dp"
        android:paddingRight="6dp">""",
    """        android:id="@+id/tabBar"
        android:layout_width="match_parent"
        android:layout_height="54dp"
        android:background="@color/tab_bar_bg"
        android:gravity="center"
        android:orientation="horizontal"
        android:paddingLeft="8dp"
        android:paddingRight="8dp">""", "tab bar")

for name in ("tabMovies", "tabLibrary", "tabSettings"):
    old = """            android:id="@+id/%s"
            android:layout_width="0dp"
            android:layout_height="match_parent"
            android:layout_margin="3dp"
            android:layout_weight="1"
            android:background="@drawable/selector_tab"
            android:focusable="true\""""
    new = """            android:id="@+id/%s"
            android:layout_width="0dp"
            android:layout_height="match_parent"
            android:layout_marginLeft="2dp"
            android:layout_marginRight="2dp"
            android:layout_weight="1"
            android:background="@drawable/selector_tab"
            android:focusable="true\""""
    # 该片段在两个 tab 里带 nextFocusLeft/Right，逐个精确替换整块
s = s.replace('android:layout_margin="3dp"', 'android:layout_marginLeft="2dp"\n            android:layout_marginRight="2dp"')
s = s.replace('android:textSize="14sp" />', 'android:textSize="13sp" />')
print("ok: tab buttons")

# 设置页标题放大一点
rep("""                    android:text="设置"
                    android:textColor="@color/text_primary"
                    android:textSize="15sp"
                    android:textStyle="bold" />""",
    """                    android:letterSpacing="0.04"
                    android:text="设置"
                    android:textColor="@color/text_primary"
                    android:textSize="19sp"
                    android:textStyle="bold" />""", "settings title")

io.open(P, "w", encoding="utf-8").write(s)
print("done")
