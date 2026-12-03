package com.backend.aurum.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.backend.aurum.domain.analytics.facade.AnalyticsFacade;
import com.backend.aurum.domain.analytics.facade.TargetFacade;
import com.backend.aurum.domain.asset.facade.AssetCategoryFacade;
import com.backend.aurum.domain.asset.facade.AssetFacade;
import com.backend.aurum.domain.asset.facade.SnapshotFacade;
import com.backend.aurum.domain.cashflow.facade.CashFlowFacade;
import com.backend.aurum.domain.mcp.tools.AurumMcpTools;
import com.backend.aurum.infrastructure.mcp.McpScopes;
import com.backend.aurum.infrastructure.mcp.McpToolAuthorization;
import com.backend.aurum.infrastructure.mcp.SecuredToolCallback;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.security.core.context.SecurityContextHolder;

class McpConfigTest {

	private static final String READ_SCOPE = "mcp:read";

	private static final String WRITE_SCOPE = "mcp:write";

	private static final String READ_TOOL_NAME = "getAssets";

	private static final String EMPTY_TOOL_INPUT = "{}";

	private final McpConfig testSubject = new McpConfig();

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void aurumMcpToolsProvider_wrapsEveryToolInASecuredCallback() {
		// GIVEN
		ToolCallbackProvider mockProvider = testSubject.aurumMcpToolsProvider(
			buildTools(),
			buildAuthorization()
		);

		// WHEN
		ToolCallback[] expectedCallbacks = mockProvider.getToolCallbacks();

		// THEN
		assertThat(expectedCallbacks).isNotEmpty();
		assertThat(expectedCallbacks).allSatisfy(callback ->
			assertThat(callback).isInstanceOf(SecuredToolCallback.class)
		);
		assertThat(expectedCallbacks)
			.extracting(callback -> callback.getToolDefinition().name())
			.contains(READ_TOOL_NAME)
			.doesNotHaveDuplicates();
	}

	@Test
	void aurumMcpToolsProvider_enforcesTheConfiguredScopesOnEveryWrappedTool() {
		// GIVEN
		ToolCallbackProvider mockProvider = testSubject.aurumMcpToolsProvider(
			buildTools(),
			buildAuthorization()
		);
		ToolCallback mockReadCallback = callbackNamed(mockProvider, READ_TOOL_NAME);

		// WHEN / THEN — no authenticated caller means no scope
		assertThatThrownBy(() -> mockReadCallback.call(EMPTY_TOOL_INPUT))
			.isInstanceOf(RuntimeException.class)
			.hasMessageContaining("Missing MCP scope for tool " + READ_TOOL_NAME);
	}

	private static AurumMcpTools buildTools() {
		return new AurumMcpTools(
			mock(AssetFacade.class),
			mock(SnapshotFacade.class),
			mock(TargetFacade.class),
			mock(AnalyticsFacade.class),
			mock(AssetCategoryFacade.class),
			mock(CashFlowFacade.class)
		);
	}

	private static McpToolAuthorization buildAuthorization() {
		return new McpToolAuthorization(new McpScopes(READ_SCOPE, WRITE_SCOPE));
	}

	private static ToolCallback callbackNamed(ToolCallbackProvider provider, String toolName) {
		return Arrays.stream(provider.getToolCallbacks())
			.filter(callback -> toolName.equals(callback.getToolDefinition().name()))
			.findFirst()
			.orElseThrow();
	}
}
