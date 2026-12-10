package dev.twonest.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 私密作品：二级页面。
 *
 * 这里的作品只在「作品」页的「私密作品」入口里出现，主页网格不混入。
 * 数据来自抖音（ProfileApi.privatePosts），拿不到就显示空态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateWorksScreen(
    profileApi: dev.twonest.app.engine.ProfileApi?,
    onClose: () -> Unit,
) {
    var posts by remember {
        mutableStateOf<List<dev.twonest.app.engine.ProfileApi.Post>>(emptyList())
    }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val profile = runCatching { profileApi?.load() }.getOrNull()
        val sec = profile?.secUid.orEmpty()
        posts = if (sec.isBlank()) {
            emptyList()
        } else {
            runCatching { profileApi?.privatePosts(sec) }.getOrNull().orEmpty()
        }
        loading = false
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("私密作品") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(AppIcons.Back, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            items(posts.size) { i ->
                CoverImage(
                    url = posts[i].cover,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.75f)
                        .padding(1.dp),
                    shape = RoundedCornerShape(2.dp),
                )
            }
            if (posts.isEmpty() && !loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(top = 80.dp)) {
                        Text(
                            "没有私密作品",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "抖音没返回私密列表时这里就是空的（接口未公开文档）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
