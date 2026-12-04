/*
 * Copyright 2026 InfAI (CC SES)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */


package org.infai.ses.senergy.operators.deduplication;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.infai.ses.senergy.models.DeviceMessageModel;
import org.infai.ses.senergy.models.InputMessageModel;
import org.infai.ses.senergy.models.MessageModel;
import org.infai.ses.senergy.operators.Config;
import org.infai.ses.senergy.operators.Helper;
import org.infai.ses.senergy.operators.Message;
import org.infai.ses.senergy.utils.ConfigProvider;
import org.junit.Assert;
import org.junit.Test;

public class DeduplicationCorrectionTest {

    private static final String CONFIG = "{\"inputTopics\":[{\"Name\":\"test\",\"FilterType\":\"DeviceId\"," +
            "\"FilterValue\":\"1\",\"Mappings\":[{\"Dest\":\"value\",\"Source\":\"value.reading.value\"}]}]}";

    private Message message(String json, boolean correction) throws Exception {
        return message(json, correction, "2020-01-01T00:10:00Z");
    }

    private Message message(String json, boolean correction, String time) throws Exception {
        ConfigProvider.setConfig(new Config(CONFIG));
        DeviceMessageModel device = new ObjectMapper().readValue(json, DeviceMessageModel.class);
        InputMessageModel input = Helper.deviceToInputMessageModel(device, "test");
        input.setInputTime(time);
        if (correction) {
            input.setCorrectionTime(time);
        }
        MessageModel model = new MessageModel();
        model.putMessage("test", input);
        Message message = new Message();
        op.configMessage(message);
        message.setMessage(model);
        return message;
    }

    private static String value(Object v) {
        return "{\"device_id\":\"1\",\"service_id\":\"s\",\"value\":{\"reading\":{\"value\":" + v + "}}}";
    }

    private static String correction(Object v, Object previous) {
        return "{\"device_id\":\"1\",\"service_id\":\"s\",\"value\":" + (v == null ? "null" : "{\"reading\":{\"value\":" + v + "}}")
                + ",\"correction\":{" + (previous == null ? "" : "\"previous\":{\"reading\":{\"value\":" + previous + "}},") + "\"source\":\"test\"}}";
    }

    private final Deduplication op = new Deduplication();

    @Test
    public void correctionSendsNothing() throws Exception {
        op.run(message(value(5), false));
        Message m = message(correction(6, 5), true);
        op.correct(m);
        Assert.assertTrue(m.getMessage().getOutputMessage().getAnalytics().isEmpty());
        Assert.assertNull(m.getMessage().getOutputMessage().getCorrection());
        Message d = message(correction(null, 6), true);
        op.correct(d);
        Assert.assertTrue(d.getMessage().getOutputMessage().getAnalytics().isEmpty());
        Assert.assertNull(d.getMessage().getOutputMessage().getCorrection());
    }

    @Test
    public void normalBehaviourIsUnchanged() throws Exception {
        Message first = message(value(3), false);
        op.run(first);
        Assert.assertEquals(3, first.getMessage().getOutputMessage().getAnalytics().get("value"));
        Message same = message(value(3), false, "2020-01-01T00:11:00Z");
        op.run(same);
        Assert.assertTrue(same.getMessage().getOutputMessage().getAnalytics().isEmpty());
        Message other = message(value(7), false, "2020-01-01T00:12:00Z");
        op.run(other);
        Assert.assertEquals(7, other.getMessage().getOutputMessage().getAnalytics().get("value"));
    }

    @Test
    public void correctionOfLastPointReplacesHeldValue() throws Exception {
        op.run(message(value(3), false, "2020-01-01T00:10:00Z"));
        op.correct(message(correction(7, 3), true, "2020-01-01T00:10:00Z"));
        Message same = message(value(7), false, "2020-01-01T00:11:00Z");
        op.run(same);
        Assert.assertTrue(same.getMessage().getOutputMessage().getAnalytics().isEmpty());
        Message old = message(value(3), false, "2020-01-01T00:12:00Z");
        op.run(old);
        Assert.assertEquals(3, old.getMessage().getOutputMessage().getAnalytics().get("value"));
    }

    @Test
    public void correctionOfEarlierPointIsIgnored() throws Exception {
        op.run(message(value(3), false, "2020-01-01T00:10:00Z"));
        op.correct(message(correction(7, 3), true, "2020-01-01T00:05:00Z"));
        Message same = message(value(3), false, "2020-01-01T00:11:00Z");
        op.run(same);
        Assert.assertTrue(same.getMessage().getOutputMessage().getAnalytics().isEmpty());
        Message other = message(value(7), false, "2020-01-01T00:12:00Z");
        op.run(other);
        Assert.assertEquals(7, other.getMessage().getOutputMessage().getAnalytics().get("value"));
    }

    @Test
    public void correctionWithoutKnownTimeIsIgnored() throws Exception {
        op.correct(message(correction(7, 3), true, "2020-01-01T00:10:00Z"));
        Message first = message(value(7), false, "2020-01-01T00:11:00Z");
        op.run(first);
        Assert.assertEquals(7, first.getMessage().getOutputMessage().getAnalytics().get("value"));
    }

    @Test
    public void deletionOfLastPointClearsHeldValue() throws Exception {
        op.run(message(value(3), false, "2020-01-01T00:10:00Z"));
        op.correct(message(correction(null, 3), true, "2020-01-01T00:10:00Z"));
        Message again = message(value(3), false, "2020-01-01T00:11:00Z");
        op.run(again);
        Assert.assertEquals(3, again.getMessage().getOutputMessage().getAnalytics().get("value"));
    }

    @Test
    public void deletionOfEarlierPointKeepsHeldValue() throws Exception {
        op.run(message(value(3), false, "2020-01-01T00:10:00Z"));
        op.correct(message(correction(null, 3), true, "2020-01-01T00:05:00Z"));
        Message same = message(value(3), false, "2020-01-01T00:11:00Z");
        op.run(same);
        Assert.assertTrue(same.getMessage().getOutputMessage().getAnalytics().isEmpty());
    }
}
