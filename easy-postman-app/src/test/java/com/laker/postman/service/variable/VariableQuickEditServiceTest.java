package com.laker.postman.service.variable;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.model.Environment;
import com.laker.postman.model.Variable;
import com.laker.postman.variable.VariableType;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

public class VariableQuickEditServiceTest {

    @Test
    public void shouldOnlyAllowPersistentScopesToBeEdited() {
        assertTrue(VariableQuickEditService.isEditable(VariableType.ENVIRONMENT));
        assertTrue(VariableQuickEditService.isEditable(VariableType.GLOBAL));
        assertTrue(VariableQuickEditService.isEditable(VariableType.GROUP));
        assertFalse(VariableQuickEditService.isEditable(VariableType.VARIABLE));
        assertFalse(VariableQuickEditService.isEditable(VariableType.ITERATION_DATA));
        assertFalse(VariableQuickEditService.isEditable(VariableType.BUILT_IN));
        assertFalse(VariableQuickEditService.isEditable(null));

        assertNull(VariableQuickEditService.readOnlyReasonKey(VariableType.ENVIRONMENT));
        assertNotNull(VariableQuickEditService.readOnlyReasonKey(VariableType.BUILT_IN));
        assertNotNull(VariableQuickEditService.readOnlyReasonKey(VariableType.VARIABLE));
        assertNotNull(VariableQuickEditService.readOnlyReasonKey(VariableType.ITERATION_DATA));
    }

    @Test
    public void shouldUpdateFirstEnabledEnvironmentVariableMatchingResolution() {
        Environment env = new Environment("dev");
        env.getVariableList().add(new Variable(false, "host", "disabled"));
        env.getVariableList().add(new Variable(true, "host", "old"));

        assertTrue(VariableQuickEditService.updateEnvironmentVariable(env, "host", "new"));

        assertEquals(env.getVariableList().get(0).getValue(), "disabled");
        assertEquals(env.get("host"), "new");
        assertFalse(VariableQuickEditService.updateEnvironmentVariable(env, "missing", "x"));
    }

    @Test
    public void shouldAddEnvironmentVariableOrEnableExistingOne() {
        Environment env = new Environment("dev");
        env.getVariableList().add(new Variable(false, "token", "old"));

        assertTrue(VariableQuickEditService.addEnvironmentVariable(env, "token", "abc"));
        assertTrue(VariableQuickEditService.addEnvironmentVariable(env, "host", "localhost"));

        assertEquals(env.getVariableList().size(), 2);
        assertEquals(env.get("token"), "abc");
        assertEquals(env.get("host"), "localhost");
        assertFalse(VariableQuickEditService.addEnvironmentVariable(env, " ", "x"));
    }

    @Test
    public void shouldUpdateInnermostGroupOwningTheVariable() {
        RequestGroup collection = group("collection", new Variable(true, "host", "outer"), new Variable(true, "port", "80"));
        RequestGroup folder = group("folder", new Variable(true, "host", "inner"));
        List<RequestGroup> chain = List.of(collection, folder);

        assertSame(VariableQuickEditService.updateGroupVariable(chain, "host", "changed"), folder);
        assertEquals(folder.getVariables().get(0).getValue(), "changed");
        assertEquals(collection.getVariables().get(0).getValue(), "outer");

        assertSame(VariableQuickEditService.updateGroupVariable(chain, "port", "8080"), collection);
        assertEquals(collection.getVariables().get(1).getValue(), "8080");

        assertNull(VariableQuickEditService.updateGroupVariable(chain, "missing", "x"));
        assertNull(VariableQuickEditService.updateGroupVariable(List.of(), "host", "x"));
    }

    @Test
    public void shouldSkipDisabledGroupVariablesLikeRequestExecution() {
        RequestGroup collection = group("collection", new Variable(true, "host", "outer"));
        RequestGroup folder = group("folder", new Variable(false, "host", "disabled-inner"));
        List<RequestGroup> chain = List.of(collection, folder);

        assertSame(VariableQuickEditService.findOwningGroup(chain, "host"), collection);
        assertSame(VariableQuickEditService.updateGroupVariable(chain, "host", "changed"), collection);
        assertEquals(collection.getVariables().get(0).getValue(), "changed");
        assertEquals(folder.getVariables().get(0).getValue(), "disabled-inner");
    }

    @Test
    public void shouldAddGroupVariableToInnermostGroup() {
        RequestGroup collection = group("collection");
        RequestGroup folder = group("folder");
        folder.setVariables(null);

        assertSame(VariableQuickEditService.addGroupVariable(List.of(collection, folder), "userId", "42"), folder);

        assertTrue(collection.getVariables().isEmpty());
        assertEquals(folder.getVariables().size(), 1);
        assertEquals(folder.getVariables().get(0).getKey(), "userId");
        assertEquals(folder.getVariables().get(0).getValue(), "42");
        assertNull(VariableQuickEditService.addGroupVariable(List.of(), "userId", "42"));
    }

    private static RequestGroup group(String name, Variable... variables) {
        RequestGroup group = new RequestGroup(name);
        group.setVariables(new ArrayList<>(List.of(variables)));
        return group;
    }
}
